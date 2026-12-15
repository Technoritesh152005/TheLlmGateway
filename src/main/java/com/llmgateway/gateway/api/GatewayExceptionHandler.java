package com.llmgateway.gateway.api;

import org.apache.coyote.Response;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.support.WebExchangeBindException;

import java.util.logging.Logger;

//handles exception for whole conroller
@RestControllerAdvice(basePackages = "com.llmgateway.gateway")
public class GatewayExceptionHandler {

    private static final Logger log = (Logger) LoggerFactory.getLogger(GatewayExceptionHandler.class);
    private static final String INVALID_REQUEST = "invalid_request_error";
    private static final String SERVER_ERROR = "server_error";

    ResponseEntity<OpenAiErrorresponse> onValidation(WebExchangeBindException e){

    }

}
