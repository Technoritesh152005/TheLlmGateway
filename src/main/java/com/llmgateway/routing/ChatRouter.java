package com.llmgateway.routing;

import com.llmgateway.provider.ChatCompletionRequest;
import com.llmgateway.provider.ChatCompletionResponse;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.stream.Stream;

//gateway api implement this so that it gives req and its up to u
public interface ChatRouter {

    //for non streaming response
    Mono<ChatCompletionResponse> chat(RoutingContext context, ChatCompletionRequest request);

    //for streaming response
    Flux<String> stream(RoutingContext context, ChatCompletionRequest request);
}
