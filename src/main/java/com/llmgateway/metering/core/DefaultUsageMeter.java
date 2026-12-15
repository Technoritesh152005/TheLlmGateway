package com.llmgateway.metering.core;

import com.llmgateway.metering.*;
import com.llmgateway.provider.ChatCompletionResponse;
import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

public class DefaultUsageMeter implements UsageMeter {

    private static final Logger log = LoggerFactory.getLogger(DefaultUsageMeter.class);
    private final TokenEstimator tokenEstimator;
    private final Clock clock;
    private final MeterRegistry registry;

    public DefaultUsageMeter(TokenEstimator tokenEstimator, Clock clock, MeterRegistry registry, UsageRecorder recorder) {
        this.tokenEstimator = tokenEstimator;
        this.clock = clock;
        this.registry = registry;
        this.recorder = recorder;
    }


    private final UsageRecorder recorder;



    @Override
    public Mono<ChatCompletionResponse> meterchat(UsageContext context, Mono<ChatCompletionResponse> call) {

        return Mono.defer(
                ()->{
                    long started = System.nanoTime();
                    AtomicBoolean finished = new AtomicBoolean();
                    //when the provider returns a response
                    return call.doOnSuccess(
                            response ->{
                                if(response != null){
                                //record the event
                                    finish(finished,context,usageof(context,response) , UsageEvent.Outcome.SUCCESS, false, started,started);
                                }
                            }
                    ).doOnError(
                            error->{
                                //gives the or release the error evetn
                                finish(finished,context,new Usage(0,0,true), UsageEvent.Outcome.ERROR, false,started,started);
                            }
                    ).doOnCancel(
                            () ->
                                    finish(
                                            finished,
                                            context,
                                            new Usage(context.estimatedPromptTokens(), 0, true),
                                            UsageEvent.Outcome.CANCELLED,
                                            false,
                                            started,
                                            started));
                });


    }

    //extracts estimated tokens
    //this gives usage all object which ahve prompt and completion tokens on estimated or correctly
    private Usage usageof(UsageContext context, ChatCompletionResponse response ){

        //if model dont return tokens-> we take their values and returns
        if(response.usage()!= null){
            return new Usage(response.usage().promptTokens(), response.usage().completionTokens(), false);
        }
        String text =
                response.choice() == null || response.choice().isEmpty() || response.choice().get(0).message() == null
                        ? ""
                        : response.choice().get(0).message().content();
        return new Usage(context.estimatedPromptTokens(), tokenEstimator.count(text),true );
    }

    //creates an usage event and u store it in usagerecord
    /** Emits the event exactly once, and never lets a metering problem break the request. */
    private void finish(
            AtomicBoolean finished,
            UsageContext context,
            Usage usage,
            UsageEvent.Outcome outcome,
            boolean streaming,
            long startedNanos,
            long firstOutputNanos) {
        if (!finished.compareAndSet(false, true)) {
            return;
        }
        try {
            long now = System.nanoTime();
            String provider = context.provider().get();
            UsageEvent event =
                    new UsageEvent(
                            context.requestId(),
                            context.tenantId(),
                            context.keyId(),
                            provider == null ? "none" : provider,
                            context.requestedModel(),
                            usage.promptTokens(),
                            usage.completionTokens(),
                            usage.estimated(),
                            outcome,
                            streaming,
                            streaming ? (firstOutputNanos - startedNanos) / 1_000_000 : (now - startedNanos) / 1_000_000,
                            (now - startedNanos) / 1_000_000,
                            context.attempts().getAsInt(),
                            clock.instant());
            recorder.record(event);
            registry.counter("gateway.usage.requests", "outcome", outcome.name().toLowerCase()).increment();
            registry.counter("gateway.usage.tokens", "type", "prompt").increment(usage.promptTokens());
            registry.counter("gateway.usage.tokens", "type", "completion").increment(usage.completionTokens());
        } catch (RuntimeException e) {
            log.error("Could not record usage for request {}", context.requestId(), e);
        }
        try {
            context.onUsage().accept(usage); // e.g. settle a token reservation
        } catch (RuntimeException e) {
            log.error("Usage callback failed for request {}", context.requestId(), e);
        }
    }

    @Override
    public Flux<String> meterStream(UsageContext context, Flux<String> chunks) {
    return Flux.defer(
            ()->{
                long started = System.nanoTime();
                //for each chunk maintain record of usage for a stream of chunks
                //this tells whether client wants usage
                StreamUsageAccumulator accumulator = new StreamUsageAccumulator(context.clientWantsUsage());
                AtomicLong firstChunkAt = new AtomicLong(0);
                AtomicBoolean finished = new AtomicBoolean();
                return chunks
                        .filter(
                                chunk-> {
                                    firstChunkAt.compareAndSet(0,Math.max(1,System.nanoTime()));
//                                    send to accumulator now to maintain usae and also
                                    return accumulator.accept(chunk);
                                }
                        ).doOnComplete(() -> finishStream(finished, context, accumulator, UsageEvent.Outcome.SUCCESS, started, firstChunkAt))
                        .doOnError(error -> finishStream(finished, context, accumulator, UsageEvent.Outcome.ERROR, started, firstChunkAt))
                        .doOnCancel(() -> finishStream(finished, context, accumulator, UsageEvent.Outcome.CANCELLED, started, firstChunkAt));
            }

    );

    }


//    /does some extra validation when streamed finished like get usage object  based ont the accumulator all chunks data which helps to make event
    private void finishStream(
            AtomicBoolean finished,
            UsageContext context,
            StreamUsageAccumulator accumulator,
            UsageEvent.Outcome outcome,
            long started,
            AtomicLong firstChunkAt
    ){
    //
        Usage usage = accumulator.sawChunks() ? accumulator.usage(context.estimatedPromptTokens()): new Usage(0,0,true);
        long firstChunk = firstChunkAt.get() == 0? System.nanoTime(): firstChunkAt.get();
        finish(finished, context, usage, outcome, true, started, firstChunk);
    }

}
