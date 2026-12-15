package com.llmgateway.metering;

import com.llmgateway.provider.ChatCompletionResponse;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.logging.Logger;

public interface  UsageMeter {




    Mono<ChatCompletionResponse> meterchat(UsageContext context, Mono<ChatCompletionResponse> response);

    Flux<String> meterStream(UsageContext context, Flux<String> chunks);
}
