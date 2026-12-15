package com.llmgateway.provider.openai;

import com.llmgateway.provider.support.*;
import com.llmgateway.provider.ChatCompletionRequest;
import com.llmgateway.provider.ChatCompletionResponse;
import com.llmgateway.provider.ProviderAdapter;
import com.llmgateway.provider.ProviderException;
import com.llmgateway.provider.support.ProviderMetrics;
import io.netty.handler.timeout.ReadTimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.Locale;
import java.util.concurrent.TimeoutException;

public class OpenAiAdapter implements ProviderAdapter {

    private static final Logger log = LoggerFactory.getLogger(OpenAiAdapter.class);
    private static final String PROVIDER = "openai";

//    WebCliwnt WebClient is a modern, non-blocking, reactive HTTP client used to make requests to external REST APIs and microservices
    private  final WebClient client;
    private  final OpenAiProperties properties;
    private  final ProviderMetrics metrics;

    public OpenAiAdapter(WebClient client, OpenAiProperties properties, ProviderMetrics metrics) {
        this.client = client;
        this.properties = properties;
        this.metrics = metrics;
        if(!properties.isConfigured()){
            log.warn("Openai api key is not set");
        }
    }

    @Override
    public String providerId() {
        return PROVIDER;
    }

    @Override
    public boolean supportsModel(String model) {
        String name = model.toLowerCase(Locale.ROOT);
        return properties.modelPrefixes().stream()
                .anyMatch(prefix -> name.startsWith(prefix.toLowerCase(Locale.ROOT)));
    }

    @Override
    public Mono<ChatCompletionResponse> chat(ChatCompletionRequest request) {
        if(!properties.isConfigured()){
            return Mono.error(ProviderException.unavailable(PROVIDER, "openai is not configured"));
        }
        Mono<ChatCompletionResponse> call =
                client
                        .post()
                        .uri("/chat/completions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer "+properties.apikey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .bodyValue(request)
                        .retrieve()
                        .onStatus(HttpStatusCode::isError , this::toException)
                        //convert json response to mono and map to response schema
                        .bodyToMono(ChatCompletionResponse.class)
                        .timeout(properties.responseTimeout())
                        .onErrorMap(error -> !(error instanceof ProviderException), OpenAiAdapter::translate );

        return metrics.timed(PROVIDER, call);
    }

    //this is a function for stream response from providers
    @Override
    public Flux<String> stream(ChatCompletionRequest request) {
        if(!properties.isConfigured()){
            return Flux.error(ProviderException.unavailable(PROVIDER,"Openai is not been configured"));
        }
        //we call a ssestream fxn where it takes webclient response entity or pipeline which helps to convert events in flux of strings
        Flux<String> chunks =
                SseStreams.dataChunks(
                        client.post()
                                .uri("/chat/completions")
                                .contentType(MediaType.APPLICATION_JSON)
                                .header(HttpHeaders.AUTHORIZATION, "Bearer "+properties.apikey())
                                .accept(MediaType.TEXT_EVENT_STREAM)
                                .bodyValue(request)
                                .retrieve()
                                .onStatus(HttpStatusCode::isError , this::toException)
                        ,
                        PROVIDER
                        ,
                        properties.responseTimeout()
                );

        return metrics.timedStream(PROVIDER,chunks);

    }

    //reads openai http erros and maps this to providerexception types
    private Mono<? extends Throwable> toException(ClientResponse response){
    int status = response.statusCode().value();
        return response
                .bodyToMono(OpenAiErrorEnvelope.class)
                .map(OpenAiErrorEnvelope::messageOrEmpty)
                // The error body may not be JSON (for example HTML from a proxy): ignore that.
                .onErrorResume(ignored -> Mono.just(""))
                .defaultIfEmpty("")
                .map(
                        message -> {
                            if (status >= 500 || status == 401 || status == 403) {
                                log.warn("OpenAI answered HTTP {}", status);
                            }
                            return ProviderException.fromUpStreamStatus(PROVIDER, status, message);
                        });
    }

    //now handling non http errors
    private static ProviderException translate(Throwable error){
        //check whether timeout exception is wraped inside somewhere
        if(hasCause(error, TimeoutException.class) || hasCause(error, ReadTimeoutException.class) ){
            return ProviderException.timeout(PROVIDER);
        }
        if(error instanceof WebClientRequestException){
            return ProviderException.unavailable(PROVIDER,"Could not reach openai");
        }
        log.warn("Unexpected OpenAI client error: {}", error.toString());
        return ProviderException.upstreamError(PROVIDER, "Unexpected response from OpenAI.");
    }

    //a error is wrapped inside a error. so it goes deep, a instance or obj is provided and inside deep it check whether this error lies in the class or extend class in  provided instance
    private static boolean hasCause(Throwable error, Class<? extends Throwable> type){
        Throwable current = error;
        for(int dep = 0 ; current != null && dep <10 ; dep++){
            if(type.isInstance(current))return true;
            current = current.getCause();
        }
        return false;
    }

}
