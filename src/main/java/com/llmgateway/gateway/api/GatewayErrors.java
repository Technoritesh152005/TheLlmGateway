package com.llmgateway.gateway.api;

import com.llmgateway.provider.ProviderException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

//these errors are been taken from provider exception nd made http resoonse error body from this
public class GatewayErrors {

    private static final Logger log = LoggerFactory.getLogger(GatewayErrors.class);

    static final String INVALID_REQUEST = "invalid_request_error";
    static final String SERVER_ERROR = "server_error";

//    maps an provider exception to http response error
    static ResponseEntity<OpenAiErrorResponse> provider(ProviderException e){
        return switch (e.kind()) {
            // Caller problems: it is safe and useful to show the explanation.
            case INVALID_REQUEST ->
                    errorMapping(HttpStatus.BAD_REQUEST, INVALID_REQUEST, "invalid_request", null, e.getMessage());
            case MODEL_NOT_FOUND ->
                    errorMapping(HttpStatus.NOT_FOUND, INVALID_REQUEST, "model_not_found", "model", e.getMessage());
            // Everything below is our/provider's problem: use generic text, never leak details.
            case UPSTREAM_AUTH -> {
                log.error("Provider {} rejected the gateway credentials. Check the API key.", e.providerId());
                yield errorMapping(
                        HttpStatus.BAD_GATEWAY,
                        SERVER_ERROR,
                        "provider_auth_failed",
                        null,
                        "The upstream provider rejected the gateway's credentials.");
            }
            case RATE_LIMITED ->
                    errorMapping(
                            HttpStatus.TOO_MANY_REQUESTS,
                            "rate_limit_error",
                            "provider_rate_limited",
                            null,
                            "The upstream provider is rate limiting requests. Please retry shortly.");
            case UPSTREAM_ERROR ->
                    errorMapping(
                            HttpStatus.BAD_GATEWAY,
                            SERVER_ERROR,
                            "provider_error",
                            null,
                            "The upstream provider returned an error.");
            case TIMEOUT ->
                    errorMapping(
                            HttpStatus.GATEWAY_TIMEOUT,
                            SERVER_ERROR,
                            "provider_timeout",
                            null,
                            "The upstream provider took too long to respond.");
            case UNAVAILABLE ->
                    errorMapping(
                            HttpStatus.SERVICE_UNAVAILABLE,
                            SERVER_ERROR,
                            "provider_unavailable",
                            null,
                            "The upstream provider is currently unavailable.");
        };
    }

    static ResponseEntity<OpenAiErrorResponse> errorMapping(HttpStatusCode status , String type, String code , String param,String message){
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_JSON)
                .body(OpenAiErrorResponse.of(message,type,param,code));
    }

    // the error which u cant do more just say unexpected error
    static ResponseEntity<OpenAiErrorResponse> unexpected(Throwable e) {
        log.error("Unexpected error in the gateway API", e);
        return errorMapping(
                HttpStatus.INTERNAL_SERVER_ERROR,
                SERVER_ERROR,
                "internal_error",
                null,
                "The gateway hit an unexpected error.");
    }
}
