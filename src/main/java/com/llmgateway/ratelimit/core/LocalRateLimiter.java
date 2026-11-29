package com.llmgateway.ratelimit.core;

import com.llmgateway.ratelimit.RateLimitDecision;
import com.llmgateway.ratelimit.RateLimitRequest;
import com.llmgateway.ratelimit.config.RateLimitProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.time.Clock;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

@Component
public class LocalRateLimiter implements Backend{

    private static final int LOCK_COUNT=64;
    //clean old data after this calls
    private static final long PURGE_EVERY_CALLS = 4_096;
    private static final long SECONDS_PER_DAY = 86_400;
    private static final double EPSILON = 1e-9;
    private static final long NANOS_PER_MILLI = 1_000_000L;

    private static final class Bucket{
        final int lock;
        double tokens;
        //this keeps track of last time bucket was updated?
        long lastNanos;
        long expiresAtNanos;

        Bucket(int lock, double tokens, long nowNanos) {
            this.lock = lock;
            this.tokens = tokens;
            this.lastNanos = nowNanos;
        }

        //it returns stored token + token till now after refilled
        double available(long nowNanos, double capacity, double refillPerSecond){
            long elapsed = Math.max(0,nowNanos-lastNanos);
            return Math.min(capacity, tokens+elapsed/1e9 * refillPerSecond);

        }
    }

    //keeps track of request per tenant per day
    public static final class Quota{
        final int lock;
        final long day;
        long used;
        Quota(int lock, long day){
            this.lock = lock;
            this.day = day;
        }
    }

    private final Clock clock;
    private final LongSupplier nanoClock;
    private final Object[] locks = new Object[LOCK_COUNT];
    private final ConcurrentHashMap<String,Bucket> buckets = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Quota> quotas = new ConcurrentHashMap<>();
    private final AtomicLong calls = new AtomicLong();

    @Autowired
    LocalRateLimiter(Clock clock) {
        this(clock, System::nanoTime);
    }

    /** For tests: a controllable monotonic clock. */
    LocalRateLimiter(Clock clock, LongSupplier nanoClock) {
        this.clock = clock;
        this.nanoClock = nanoClock;
        for (int i = 0; i < LOCK_COUNT; i++) {
            locks[i] = new Object();
        }
    }

    @Override
    public Mono<RateLimitDecision> tryAcquire(RateLimitRequest request, RateLimitProperties.TierPolicy policy) {
        //return the mono lazily when someone subscribed it then only
        return Mono.fromSupplier(()->acquire(request, policy));
    }

    RateLimitDecision acquire(RateLimitRequest request, RateLimitProperties.TierPolicy policy){
        long nowNanos = nanoClock.getAsLong();
        long epochSecond = clock.instant().getEpochSecond();
        long day = epochSecond / SECONDS_PER_DAY;
        long secondsToReset = SECONDS_PER_DAY - (epochSecond % SECONDS_PER_DAY);
        int lock = lockOf(request.tenantId());

        RateLimitDecision decision;
        synchronized (locks[lock]){
            decision = evaluate(request, policy, lock, nowNanos, day, secondsToReset);
        }
        if (calls.incrementAndGet() % PURGE_EVERY_CALLS == 0) {
            purge(nowNanos, day);
        }
        return decision;
    }

    public RateLimitDecision evaluate(
            RateLimitRequest request,
            RateLimitProperties.TierPolicy policy,
            int lock,
            long nowNanos,
            long day,
            long secondsToReset
    ){
    //handling quota limit as per limit
        //first handle quota limit then chekc for api and tenant bucket
        Quota quota = null;
        long quotalimit = policy.dailyQuota();
        if(quotalimit>0){
            //add key as tenantid + todaydate and key is limit
            quota = quotas.computeIfAbsent(request.tenantId()+":"+day, id->new Quota(lock,day));
            if(quota.used+1 > quotalimit  ){
                long waitMillis = secondsToReset * 1000;
                return RateLimitDecision.denied(RateLimitDecision.Reason.QUOTA,quotalimit,0,waitMillis,waitMillis);
            }
        }

        RateLimitProperties.Limit keyLimit = policy.key();
        RateLimitProperties.Limit tenantLimit = policy.tenant();

        Bucket keys = buckets.computeIfAbsent("K:"+request.keyId(),id-> new Bucket(lock, keyLimit.burstTime(), nowNanos));
        Bucket tenant =
                buckets.computeIfAbsent("t:" + request.tenantId(), id -> new Bucket(lock, tenantLimit.burstTime(), nowNanos));
        double keyTokens = keys.available(nowNanos,keyLimit.burstTime(),keyLimit.refilPerSecond());
        double tenantTokens = tenant.available(nowNanos, tenantLimit.burstTime(), tenantLimit.refilPerSecond());

        //both tokens are checked to avoid suppose api has but tenant over still u cant my man
        if(keyTokens < 1-EPSILON){
            return deniedByBucket(RateLimitDecision.Reason.KEY_RATE, keyLimit, keyTokens);
        }
        if (tenantTokens < 1 - EPSILON) {
            return deniedByBucket(RateLimitDecision.Reason.TENANT_RATE, tenantLimit, tenantTokens);
        }

        //now store the updated value
        keyTokens = Math.max(0,keyTokens-1);
        tenantTokens = Math.max(0,tenantTokens-1);
        //while storing the token with key u need key balance now time(last updated) and limit

        store(keys, keyTokens, nowNanos,keyLimit);
        store(tenant,tenantTokens,nowNanos,tenantLimit);
        if(quota!= null){
            quota.used = quota.used+1;
        }
        long keyRemaining = (long)Math.floor(keyTokens);
        long tenantRemaining = (long) Math.floor(tenantTokens);
        return keyRemaining <= tenantRemaining?
                RateLimitDecision.allowed(keyLimit.burstTime(),keyRemaining, millisFor(keyLimit.burstTime()-keyTokens, keyLimit))
        :
        RateLimitDecision.allowed(
                tenantLimit.burstTime(), tenantRemaining, millisFor(tenantLimit.burstTime() - tenantTokens, tenantLimit));
    }

    private static RateLimitDecision deniedByBucket(RateLimitDecision.Reason reason, RateLimitProperties.Limit limit, double tokens) {
        return RateLimitDecision.denied(
                reason,
                limit.burstTime(),
                (long) Math.floor(tokens),
                millisFor(1 - tokens, limit),
                millisFor(limit.burstTime() - tokens, limit));
    }
    private static void store(Bucket bucket, double tokens , long nownanos, RateLimitProperties.Limit limit){
        bucket.tokens = tokens;
        bucket.lastNanos = nownanos;
        bucket.expiresAtNanos = nownanos +millisFor(limit.burstTime(), limit) * NANOS_PER_MILLI + 1_000 * NANOS_PER_MILLI;
    }
    private static <UUID> int lockOf(UUID tenantId) {
        return (tenantId.hashCode() & 0x7fffffff) % LOCK_COUNT;
    }
    private void purge(long nowNanos, long today) {
        buckets.forEach(
                (id, bucket) -> {
                    synchronized (locks[bucket.lock]) {
                        if (bucket.expiresAtNanos - nowNanos <= 0) {
                            buckets.remove(id, bucket);
                        }
                    }
                });
        quotas.forEach(
                (id, quota) -> {
                    if (quota.day != today) {
                        synchronized (locks[quota.lock]) {
                            quotas.remove(id, quota);
                        }
                    }
                });
    }

    /** For tests: how many buckets are currently remembered. */
    int bucketCount() {
        return buckets.size();
    }

    void purgeNow() {
        purge(nanoClock.getAsLong(), clock.instant().getEpochSecond() / SECONDS_PER_DAY);
    }

    private static long millisFor(double missing, RateLimitProperties.Limit limit) {
        if (missing <= 0) {
            return 0;
        }
        return (long) Math.ceil(missing / limit.refilPerSecond() * 1_000);
    }
}
