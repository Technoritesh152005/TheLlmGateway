package com.llmgateway.gateway.api;

import com.llmgateway.provider.*;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.concurrent.atomic.AtomicBoolean;

@RestController
public class ChatCompletionController {
    private static final ServerSentEvent<String> DONE = event("[DONE]");
    private static final Logger log = LoggerFactory.getLogger(ChatCompletionController.class);

    //makes all provider reay boss
    private final ProviderRegistry providers;
    ChatCompletionController(ProviderRegistry p){
        this.providers = p;
    }

    @PostMapping(path = "/v1/chat/completions")
    Mono<ResponseEntity<Object>> create(@Valid @RequestBody ChatCompletionRequest request) {
        Boolean stream = Boolean.TRUE.equals(request.stream());

        //if stream enabled buth in options not means there is some vague or inconsistency so we leave apierrorexceptions
        if (!stream && request.streamOptions() != null) {
            return Mono.error(
                    new ApiException(
                            HttpStatus.BAD_REQUEST,
                            "invalid_request_error",
                            "invalid_stream_options",
                            "stream_options",
                            "Stream_options can only be used when stream is Trueeeeee....."
                    )
            );

        }
        ProviderAdapter provider = providers.forModel(request.model());
        if (stream) {
            //return a mono
            return Mono.just(
                    ResponseEntity.ok()
                            //set the content or respnse tye to be stream
                            .contentType(MediaType.TEXT_EVENT_STREAM)
                            //no cache
                            .cacheControl(CacheControl.noCache())
                            //telling nginx to not buffer to prevent all data to receive at once
                            .header("X-Accel-Buffering", "no")
                            //put flux of events into mono
                            .body((Object) sseStream(provider, request))
            );
        }
        return provider.chat(request)
                //gets a mono of chatCompletionresponse and wrapsi in responseentity<Object
                .map(response -> ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body((Object) response));

    }

    //this tales adapter and communicate with stream config and to stream endpoints of that particular provider stream
    Flux<ServerSentEvent<String>> sseStream(ProviderAdapter adapter, ChatCompletionRequest request){
        return Flux.defer(
                ()->{
                    // State is created per request (inside defer), never shared between requests.
                    AtomicBoolean started = new AtomicBoolean();
                    return adapter
                            .stream(request)
                            .doOnNext(chunk -> started.set(true))
                            //convert the chunk in sse event
                            .map(chunk -> ChatCompletionController.event(chunk))
                            //atlast append DONE stating that provider is been completed by sending all stream/chunks
                            .concatWith(Mono.just(DONE))
                            .onErrorResume(
                                    error->{
                                        if (!started.get()) {
                                            return Flux.<ServerSentEvent<String>>error(error);
                                        }
                                        log.warn("Stream broke after it had started: {}", error.toString());
                                        return Flux.just(errorEvent(error));
                                    }
                            );

                }
        );
    }

    //this converts error or exception into events cause the 200 response has already been went and now u cant change to 502 or anything
    private static ServerSentEvent<String> errorEvent(Throwable error){
        ResponseEntity<OpenAiErrorResponse> mapped;
        if(error instanceof ProviderException){
            ProviderException providererror  = (ProviderException) error;
            mapped = GatewayErrors.provider(providererror);
        }else{
            GatewayErrors.unexpected(error);
        }

        OpenAiErrorResponse body = mapped.getBody();
        String json = body.toJson();
        return event(json);
    }

    //builds a event or stream of Done from ur end
    private static ServerSentEvent<String> event(String data) {
        return ServerSentEvent.builder(data).build();
    }
}
