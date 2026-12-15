package com.llmgateway.provider.support;

import com.llmgateway.provider.ProviderException;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Measures how long each provider call takes and how it ended. Shows up on the metrics port as
 * gateway.provider.requests{provider, outcome} (with percentiles), which is exactly the data we
 * need for the latency numbers in Phase 9.
 *
 * <p>Tags are only provider + outcome. The model name is NOT a tag on purpose: callers choose it,
 * so it could create endless metric series and exhaust memory.
 */
@Component
public class ProviderMetrics {

    private final MeterRegistry registry;

    public ProviderMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    /** Wraps a provider call: starts a stopwatch when subscribed, records the outcome at the end. */
    public <T> Mono<T> timed(String provider, Mono<T> call) {
        return Mono.defer(
                () -> {
                    Timer.Sample sample = Timer.start(registry);
                    return call.doOnSuccess(value -> stop(sample, provider, "success"))
                            .doOnError(error -> stop(sample, provider, outcomeOf(error)))
                            .doOnCancel(() -> stop(sample, provider, "cancelled"));
                });
    }

    /**
     * Same idea for streams. Records two things:
     *
     * <ul>
     *   <li>gateway.provider.stream{provider, outcome}: the TOTAL stream duration
     *   <li>gateway.provider.stream.first_chunk{provider}: time until the FIRST chunk arrived. This
     *       is the "time to first token" users actually feel, the key latency number for LLMs.
     * </ul>
     */
    public <T> Flux<T> timedStream(String provider, Flux<T> stream) {
        return Flux.defer(
                () -> {
                    Timer.Sample total = Timer.start(registry);
                    Timer.Sample firstChunk = Timer.start(registry);
                    AtomicBoolean gotFirst = new AtomicBoolean();
                    return stream
                            .doOnNext(
                                    chunk -> {
                                        if (gotFirst.compareAndSet(false, true)) {
                                            firstChunk.stop(
                                                    Timer.builder("gateway.provider.stream.first_chunk")
                                                            .description("Time until the first streamed chunk")
                                                            .tag("provider", provider)
                                                            .publishPercentileHistogram()
                                                            .register(registry));
                                        }
                                    })
                            .doOnComplete(() -> stopStream(total, provider, "success"))
                            .doOnError(error -> stopStream(total, provider, outcomeOf(error)))
                            .doOnCancel(() -> stopStream(total, provider, "cancelled"));
                });
    }

    private void stopStream(Timer.Sample sample, String provider, String outcome) {
        sample.stop(
                Timer.builder("gateway.provider.stream")
                        .description("Provider stream duration by outcome")
                        .tag("provider", provider)
                        .tag("outcome", outcome)
                        .publishPercentileHistogram()
                        .register(registry));
    }

    private static String outcomeOf(Throwable error) {
        if (error instanceof ProviderException providerError) {
            return providerError.kind().name().toLowerCase(Locale.ROOT);
        }
        return "error";
    }

    private void stop(Timer.Sample sample, String provider, String outcome) {
        sample.stop(
                Timer.builder("gateway.provider.requests")
                        .description("Provider call duration by outcome")
                        .tag("provider", provider)
                        .tag("outcome", outcome)
                        .publishPercentileHistogram()
                        .register(registry));
    }
}
