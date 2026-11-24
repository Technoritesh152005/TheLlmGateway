package com.llmgateway.provider;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

//common implementation so that gateway no need to have seperate code to communicate with diff llm
public interface ProviderAdapter {

    String providerId();

    boolean supportsModel(String model);

    Mono<ChatCompletionResponse> chat (ChatCompletionRequest request);

    Flux<String> stream(ChatCompletionRequest request);

}
