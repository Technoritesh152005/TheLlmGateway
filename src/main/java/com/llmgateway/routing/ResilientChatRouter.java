package com.llmgateway.routing;

import com.llmgateway.provider.*;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.awt.print.PrinterException;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import java.util.logging.Logger;
import java.util.stream.Stream;

public class ResilientChatRouter implements ChatRouter{

    private static final Logger logger = (Logger) LoggerFactory.getLogger(ResilientChatRouter.class);

    private final RoutePlanner planner;
    private final RoutingProperties properties;
    private final ProviderRegistry providers;

    public ResilientChatRouter(RoutePlanner planner, RoutingProperties properties, ProviderRegistry providers, ProviderGuard guard, LatencyTracker tracker, MeterRegistry registry) {
        this.planner = planner;
        this.properties = properties;
        this.providers = providers;
        this.guard = guard;
        this.tracker = tracker;
        this.registry = registry;
    }

    private final ProviderGuard guard;
    private final LatencyTracker tracker ;
    private final MeterRegistry registry;



    @Override
    public Mono<ChatCompletionResponse> chat(RoutingContext context, ChatCompletionRequest request) {
        //u get a request and a context of routing, get a list of target providers from model
        return Mono.defer(() -> chatAttempt(planner.plan(request.model(), allowFallback(context)), 0, context, request));
    }

    @Override
    public Flux<String> stream(RoutingContext context, ChatCompletionRequest request) {
        return Flux.defer(()-> streamAttempt(planner.plan(request.model(), allowFallback(context)), 0,context,request));
    }

    private boolean allowFallback(RoutingContext context){
        return context.allowFallback() && properties.fallbackTiers().contains(context.tier());
    }
    //u get a lost of provider(if real name only one provider no fallback and if virtual names then yes fallback)
    private Mono<ChatCompletionResponse> chatAttempt(
    List<RouteTarget> list , int index, RoutingContext context, ChatCompletionRequest request
    ){
        RouteTarget target = list.get(index);
        context.trace().attempted();
        long started = System.nanoTime();
        Mono<ChatCompletionResponse> call = Mono.defer(
                //in ur
                ()-> adapter(target).chat(request.withModel(target.model())));

        return guard
                .guard(target.providerId(), call)
                //u get this when someone subscribes to ur pipeline
                .doOnSuccess(
                        response -> {
                            context.trace().servedBy(target.providerId());
                            tracker.record(target.providerId(), (System.nanoTime() - started) / 1_000_000.0);
                            count(target, "success");
                        })
                .onErrorResume(
                        ProviderException.class,
                        error -> next(list, index , target, error, ()->chatAttempt(list,index+1,context,request))
                );


    }

    private Flux<String> streamAttempt(
          List<RouteTarget> list ,
          int index ,
          RoutingContext context,
          ChatCompletionRequest request
    ){
    RouteTarget target = list.get(index);
    context.trace().attempted();
    long started = System.nanoTime();

        AtomicBoolean firstChunk = new AtomicBoolean();
        //creating reactive pipeline only
        Flux<String> call = Flux.defer(()->adapter(target).stream(request.withModel(target.model())));

        return guard.guard(
                target.providerId(), call
        ).doOnNext(
                chunk->{
                    if(firstChunk.compareAndSet(false,true)){
                        //hurray we got the first chunk
                        context.trace().servedBy(target.providerId());
                        tracker.record(target.providerId(), (System.nanoTime()-started) / 1_000_000.0);
                        count(target,"success");
                    }
                }
        ).onErrorResume(
                ProviderException.class,
                error->{
                    //ig got first chunk and then error
                    if(firstChunk.get()){
                        //answer already gave, cannot switch provider now
                        return Flux.error(error);
                    }
                    return nextStream(list, index , target, error , ()-> streamAttempt(list,index+1,context,request));
                }
        );
    }

//after failing we try next model-> this is for non streamig respoonse
    private Mono<ChatCompletionResponse> next(
            List<RouteTarget> list ,
            int index ,
            RouteTarget target,
            ProviderException error,
            Supplier<Mono<ChatCompletionResponse>> fallback
    ){
        //mark the failed model in registry
    count(target,error.kind().name().toLowerCase(Locale.ROOT));
    if(error.retry() && index+1 < list.size()){
        logFallback(target, list.get(index+1), error);
        fallback.get();
    }
    return Mono.error(error);
    }

    private Flux<String> nextStream(
            List<RouteTarget> plan,
            int index,
            RouteTarget failed,
            ProviderException error,
            Supplier<Flux<String>> fallback
    ){
        count(failed, error.kind().name().toLowerCase(Locale.ROOT));
        if (error.retry() && index + 1 < plan.size()) {
            logFallback(failed, plan.get(index + 1), error);
            return fallback.get();
        }
        return Flux.error(error);
    }

    private void logFallback(RouteTarget from, RouteTarget to, ProviderException error) {
        logger.warn("Provider {} failed ({}), falling back to {}", from.providerId(), error.kind(), to.providerId());
        registry
                .counter("gateway.routing.fallbacks", "from", from.providerId(), "to", to.providerId())
                .increment();
    }
    //return the adapter name by model name or provider id
    private ProviderAdapter adapter(RouteTarget target){
        return providers.byId(target.providerId()).orElseThrow();
    }

    private void count(RouteTarget target, String outcome){
        registry.counter("gateway.routing.attempts","provider", target.providerId(),"outcome",outcome).increment();
    }
}
