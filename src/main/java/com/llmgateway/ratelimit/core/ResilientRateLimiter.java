package com.llmgateway.ratelimit.core;

import com.llmgateway.ratelimit.RateLimitDecision;
import com.llmgateway.ratelimit.RateLimitRequest;
import com.llmgateway.ratelimit.RateLimiter;
import com.llmgateway.ratelimit.config.RateLimitProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.w3c.dom.css.Counter;
import reactor.core.publisher.Mono;

import java.util.Locale;
import java.util.Optional;
import java.util.Timer;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.TimeoutException;
import java.util.function.LongSupplier;

import static com.llmgateway.ratelimit.core.BackendCircuit.nonZero;

@Component
public class ResilientRateLimiter implements RateLimiter {

    private static final Logger log = LoggerFactory.getLogger(ResilientRateLimiter.class);

    private final RateLimitProperties properties;
    private final Backend redis;
    private final Backend local;
    private final BackendCircuit circuit;
    private final DenyCache denyCache;
    private final MeterRegistry registry;
    private final ConcurrentHashMap<String, Counter> counter = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, Timer> timers = new ConcurrentHashMap<>();

    @Autowired
    ResilientRateLimiter(
            RateLimitProperties properties, RedisBackend redis, LocalRateLimiter local, MeterRegistry registry) {
        //calls 2nd constructor
        this(properties, redis, local, registry, System::nanoTime);

    }
    /** For tests: fake backends and a controllable clock. */
    ResilientRateLimiter(
            RateLimitProperties properties,
            Backend redis,
            Backend local,
            MeterRegistry registry,
            LongSupplier nanoClock) {
        this.properties = properties;
        this.redis = redis;
        this.local = local;
        this.registry = registry;
        this.circuit = new BackendCircuit(nanoClock, properties.redisCooldown().toNanos());
        this.denyCache = new DenyCache(nanoClock);
    }


    @Override
    public Mono<RateLimitDecision> tryAcquire(RateLimitRequest request) {

        if(!properties.enabled()){
            return Mono.just(RateLimitDecision.unlimited());
        }

        //check in denycache whether this request is under rate limit rejection cache
        Optional<RateLimitDecision> blocked = denyCache.checkfor(request);
        //if blocked then just increment the metrucs and return the blocked request. dont call redis
        if(blocked.isPresent()){
        count(blocked.get(),"cache");
        return Mono.just(blocked.get());
        }
        //this gets limit of key , tenant and daily quota so that u can decide as per limit
        RateLimitProperties.TierPolicy tierPolicy = properties.policyFor(request.tier());
        return decide(request,tierPolicy)
                .doOnNext(decision ->
                {
                    if(decision.denied()){
                        denyCache.remember(request,decision);
                    }
                });
    }


    private Mono<RateLimitDecision> decide(RateLimitRequest request , RateLimitProperties.TierPolicy tierPolicy){
        if(properties.backend() == RateLimitProperties.BackendType.MEMORY){
            return timed("local", local.tryAcquire(request, tierPolicy)).doOnNext(d -> count(d,"local_degraded"))
        }

        //now execute backend redis-> but check if circuit is open
        BackendCircuit.Permit permit= circuit.acquire();
        if(permit == BackendCircuit.Permit.SKIP){
            return degrade(request,tierPolicy);
        }

        //it calls timed and timed does measure latency
        //it throws timeoutexception if not comed under timeout
        return timed("redis", redis.tryAcquire(request,tierPolicy).timeout(properties.redisTimeout()))
                .doOnNext(
                        //if redis gave answer mark circuit as whatever, if probe amrk as probe and default is closed only
                        decision -> {
                            circuit.onSuccess(permit);
                            count(decision,"redis");
                        }
                )
                .onErrorResume(
                        error-> {
                            //open the circuit for cooldown
                            circuit.onFailure();
                            counter("gateway.ratelimit.backend.errors", "kind", kindOf(error)).increment();
                            // One log line per cooldown at most: while the circuit is open we do not try Redis.
                            log.warn(
                                    "Rate limiter backend (Redis) failed, fail mode is {}: {}",
                                    properties.failmode(),
                                    error.toString());
                            return degrade(request, tierPolicy);
                        }
                );


    }

    //fallback when redis is unavailable
    private Mono<RateLimitDecision> degrade(RateLimitRequest request, RateLimitProperties.TierPolicy policy){
    return switch (properties.failmode()){
        case LOCAL -> local.tryAcquire(request,policy).doOnNext(d->count(d,"local_degraded"));
        case OPEN -> {
            RateLimitDecision open = RateLimitDecision.unlimited();
            count(open, "fail_open");
            yield Mono.just(open);
        }
        case CLOSED -> {
            RateLimitDecision closed = RateLimitDecision.unavailable();
            count(closed, "fail_closed");
            yield Mono.just(closed);
        }

    };
    }

    private Mono<RateLimitDecision> timed(String source, Mono<RateLimitDecision> call) {
        return Mono.defer(
                () -> {
                    Timer.Sample sample = Timer.start(registry);
                    return call.doFinally(
                            signal ->
                                    sample.stop(
                                            timers.computeIfAbsent(
                                                    source,
                                                    s ->
                                                            Timer.builder("gateway.ratelimit.check")
                                                                    .description("Duration of the rate-limit decision by backend")
                                                                    .tag("source", s)
                                                                    .publishPercentileHistogram()
                                                                    .register(registry))));
                });
    }


    //increments the metrics. if deny cache if just maintains the metrics for it
    private void count(RateLimitDecision decision, String source) {
        counter(
                "gateway.ratelimit.decisions",
                "result",
                decision.allowed() ? "allowed" : "denied",
                "reason",
                decision.reason().name().toLowerCase(Locale.ROOT),
                "source",
                source)
                .increment();
    }
    private Counter counter(String name, String... tags) {
        String id = name + String.join("|", tags);
        return counters.computeIfAbsent(id, i -> Counter.builder(name).tags(tags).register(registry));
    }


    private static String kindOf(Throwable error) {
        return error instanceof TimeoutException ? "timeout" : "error";
    }

    /** For tests. */
    boolean circuitOpen() {
        return circuit.isOpen();
    }

}
