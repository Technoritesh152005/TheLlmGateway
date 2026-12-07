package com.llmgateway.provider.compatible;

import com.llmgateway.provider.*;
import com.llmgateway.provider.support.ProviderMetrics;
import com.llmgateway.provider.support.SseStreams;
import io.netty.handler.timeout.ReadTimeoutException;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.netty.resources.ConnectionProvider;

import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeoutException;
import java.util.logging.Logger;



//it gives adapter my boy
public class CompatibleProviderAdapter implements ProviderAdapter , DisposableBean {


    private static final Logger log = (Logger) LoggerFactory.getLogger(CompatibleProviderAdapter.class);

    private final String providerId;
    private final CompatibleProvidersProperties.Settings settings;
    private final WebClient client;
    private final keyPool keyPool;
    private final ConnectionProvider pool;
    private final ProviderMetrics metrics;
    private final String namespace ; //like "groq/

    CompatibleProviderAdapter(String providerId, CompatibleProvidersProperties.Settings settings, WebClient client, ConnectionProvider pool , ProviderMetrics metrics){
        this.providerId = providerId;
        this.settings = settings;
        this.client = client;
        this.pool = pool;
        this.keyPool = new keyPool(settings.apiKeys(), System::nanoTime, java.time.Duration.ofSeconds(30));;
        this.metrics = metrics;
        this.namespace = providerId+"/";
    }


    @Override
    public String providerId() {
        return providerId;
    }

    @Override
    public boolean supportsModel(String model) {
        String name = model.toLowerCase(Locale.ROOT);
        if (name.startsWith(namespace)) {
            return name.length() > namespace.length(); // "groq/" alone is not a model
        }
        return settings.modelPrefixes().stream()
                .anyMatch(prefix -> !prefix.isBlank() && name.startsWith(prefix.toLowerCase(Locale.ROOT)));
    }

    // a method to communicate with provider api
    @Override
    public Mono<ChatCompletionResponse> chat(ChatCompletionRequest request) {
        if(!settings.isConfigured()){
            return Mono.error(ProviderException.unavailable(providerId,"The provider is not been configured"));
        }
        String key = keyPool.next();
        Mono<ChatCompletionResponse> call = client
                .post()
                .uri("/chat/completions")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + key)
                .contentType(MediaType.APPLICATION_JSON)
                //we just adjust or modify ur request. why? check it in upstreamreq fxn
                .bodyValue(upstreamRequest(request))
                .retrieve()
                //it handles http error codes my bro..
                //if status code is of error call this function
                .onStatus(
                        status -> status.isError(),
                        response -> this.toException(response,key)
                )
                .bodyToMono(ChatCompletionResponse.class)
                .timeout(settings.responseTimeout())
                .onErrorMap(error->!(error instanceof ProviderException), this::translate);
    return metrics.timed(providerId,call);
    }

    @Override
    public Flux<String> stream(ChatCompletionRequest request) {
        if(!settings.isConfigured()){
            return Flux.error(ProviderException.unavailable(providerId,providerId+" is not configured for streaming"));
        }

        String key = keyPool.next();
        Flux<String> chunks = SseStreams.dataChunks(
                client.post()
                        .uri("/chat/completions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer "+key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_EVENT_STREAM)
                        .retrieve()
                //this returns a response object or dead pipeline of this fluc
                        .onStatus(HttpStatusCode::isError, response -> toException(response,key))
                ,
                providerId,
                settings.responseTimeout()
        ).onErrorMap(error -> !(error instanceof ProviderException), this::translate);

        return metrics.timedStream(providerId,chunks);
    }

    private ChatCompletionRequest upstreamRequest(ChatCompletionRequest request) {
        //if the client sends groq/modelname remove groq from it
        ChatCompletionRequest adjusted = request.withModel(stripNamespace(request.model()));
        //we change dev to system cause some provider have no developer as a role
        boolean hasDeveloperRole =
                request.messages().stream().anyMatch(message -> "developer".equals(message.role()));
        if (!hasDeveloperRole) {
            return adjusted;
        }
        List<ChatMessage> messages =
                request.messages().stream()
                        .map(
                                message ->
                                        "developer".equals(message.role())
                                                ? new ChatMessage("system", message.content(), message.name())
                                                : message)
                        .toList();
        return adjusted.withMessages(messages);
    }

    private String stripNamespace(@NotBlank @Size(max = 128) String model) {
        return model.toLowerCase(Locale.ROOT).startsWith(namespace)
                ? model.substring(namespace.length())
                : model;
    }


    /** Spring calls this on shutdown: close this provider's connection pool. */
    @Override
    public void destroy() {
        if (pool != null) {
            pool.dispose();
        }
    }
    //this takes http error codes and call respective provider exceptiion types
    private Mono<? extends Throwable> toException(ClientResponse response, String key ){
        int status = response.statusCode().value();
        if(status == 429 || status == 401 || status == 403){
            keyPool.rest(key);
        }
        return
                response.bodyToMono(String.class)
                        .onErrorResume(ignored->Mono.just(""))
                        .defaultIfEmpty("")
                        .map(body-> toProviderException(status, UpStreamErrorMessage.extract(body) ))
    }
    ProviderException toProviderException(int status , String message){
        int effectiveStatus = status;
        // Gemini reports a wrong API key as HTTP 400 "API key not valid". That is OUR credential
        // problem, not the caller's mistake, so treat it like a 401.
        if (status == 400 && message.toLowerCase(Locale.ROOT).contains("api key not valid")) {
            effectiveStatus = 401;
        }
        if (effectiveStatus >= 500 || effectiveStatus == 401 || effectiveStatus == 403) {
            log.warn("Provider '{}' answered HTTP {}", providerId, effectiveStatus);
        }
        return ProviderException.fromUpStreamStatus(providerId, effectiveStatus, message);
    }

    //turns deep grounded level errors to a error to understand by our own
    //and which still cant be handled is still maintained a common format of ProviderException
    ProviderException translate(Throwable error) {
        if (hasCause(error, TimeoutException.class) || hasCause(error, ReadTimeoutException.class)) {
            return ProviderException.timeout(providerId);
        }
        if (error instanceof WebClientRequestException) {
            return ProviderException.unavailable(providerId, "Could not reach " + providerId + ".");
        }
        log.warn("Unexpected {} client error: {}", providerId, error.toString());
        return ProviderException.upstreamError(providerId, "Unexpected response from " + providerId + ".");
    }
    private static boolean hasCause(Throwable error, Class<? extends Throwable> type) {
        Throwable current = error;
        for (int depth = 0; current != null && depth < 10; depth++) {
            if (type.isInstance(current)) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    /** Spring calls this on shutdown: close this provider's connection pool. */
    
}
