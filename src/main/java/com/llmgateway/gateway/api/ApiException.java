package com.llmgateway.gateway.api;

import org.springframework.http.HttpStatus;

/**
 * An error the gateway API itself decides to return (not a provider failure).
 * JS idea: like throwing an error object that carries an HTTP status and a code.
 */
class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String type;
    private final String code;
    private final String param;

    ApiException(HttpStatus status, String type, String code, String param, String message) {
        super(message, null, false, false); // no stack trace: this is expected control flow
        this.status = status;
        this.type = type;
        this.code = code;
        this.param = param;
    }

    HttpStatus status() {
        return status;
    }

    String type() {
        return type;
    }

    String code() {
        return code;
    }

    String param() {
        return param;
    }
}
