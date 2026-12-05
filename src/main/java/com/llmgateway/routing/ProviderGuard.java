package com.llmgateway.routing;

import com.llmgateway.provider.ChatCompletionResponse;
import com.llmgateway.provider.ProviderException;
import io.github.resilience4j.bulkhead.BulkheadConfig;
import io.github.resilience4j.bulkhead.BulkheadFullException;
import io.github.resilience4j.bulkhead.BulkheadRegistry;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.micrometer.tagged.TaggedBulkheadMetrics;
import io.github.resilience4j.micrometer.tagged.TaggedCircuitBreakerMetrics;
import io.github.resilience4j.reactor.bulkhead.operator.BulkheadOperator;
import io.github.resilience4j.reactor.circuitbreaker.operator.CircuitBreakerOperator;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;

//each ai provider has seperate circuit breaker and bulkhead
//cause one effect mst not effect others
@Component
public class ProviderGuard {

    //manages multiple registry of circuit breaker
    private final CircuitBreakerRegistry breakers;
    private final BulkheadRegistry bulkheads;
    private final RoutingProperties.Resilience settings ;

    ProviderGuard(
            RoutingProperties properties , MeterRegistry meterRegistry
    ){
       this.settings = properties.resilience();
       this.breakers = CircuitBreakerRegistry.of(
               CircuitBreakerConfig.custom()
                       .failureRateThreshold(settings.failureRateThreshold())
                       .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
                       .slidingWindowSize(settings.slidingWindowSize())
                       .minimumNumberOfCalls(settings.minimumCalls())
                       .waitDurationInOpenState(settings.openStateWait())
                       .permittedNumberOfCallsInHalfOpenState(settings.halfOpenCalls())
                       //record providerexception error
                       .recordException(error-> error instanceof ProviderException e && e.retry())
                       //if stomach is full dont count its error
                       .ignoreException(BulkheadFullException.class)
                       .build()
       );
       this.bulkheads =
               BulkheadRegistry.of(
                       BulkheadConfig.custom()
                               .maxConcurrentCalls(settings.maxConcurrentCallsPerProvider())
                               //if one provider bulk if full dont wait. just reject it so that it can go to some other provider
                               .maxWaitDuration(Duration.ZERO)
                               .build()
               );

        TaggedCircuitBreakerMetrics.ofCircuitBreakerRegistry(breakers)
                .bindTo(meterRegistry);

        TaggedBulkheadMetrics.ofBulkheadRegistry(bulkheads)
                .bindTo(meterRegistry);
    }

    //get the state of circuitbreaker. this states if true no connection accepted
    boolean isOpen(String providerId){
        return breakers.circuitBreaker(providerId).getState() == CircuitBreaker.State.OPEN;
    }

    //appluy guard for non streaming response
    <T> Mono<T> guard(String providerId ,Mono<T> call){
        return call.transformDeferred(BulkheadOperator.of(bulkheads.bulkhead(providerId)))
                .transformDeferred(CircuitBreakerOperator.of(breakers.circuitBreaker(providerId)))
                .onErrorMap(error -> translate(providerId, error));
    }

    //handles streaming and handles circuit breaker and bulkhead circuit
    <T> Flux<T> guard(String providerId, Flux<T> call) {
        return call.transformDeferred(BulkheadOperator.of(bulkheads.bulkhead(providerId)))
                .transformDeferred(CircuitBreakerOperator.of(breakers.circuitBreaker(providerId)))
                .onErrorMap(error -> translate(providerId, error));
    }

    private static Throwable translate(String providerId , Throwable error){
       //if circuit breaker is open it throws error and we convert this error into our providerexception type
        if(error instanceof CallNotPermittedException){
            return ProviderException.unavailable(providerId, providerId+" is temporarily skipped (circuit breaker is open)");
        }
        if(error instanceof BulkheadFullException){
            return ProviderException.unavailable(providerId , providerId + " is facing huge request at a time Maayeeyyy....Its at concurrency limit");
        }
        return error;
    }
}
