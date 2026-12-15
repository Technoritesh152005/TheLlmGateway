package com.llmgateway.gateway.api;

import org.springframework.http.StreamingHttpOutputMessage;
record OpenAiErrorResponse(Body error) {

    record Body(String message, String type, String param, String code) {}

    static OpenAiErrorResponse of(String message, String type, String param, String code) {
        return new OpenAiErrorResponse(new Body(message, type, param, code));
    }
}
