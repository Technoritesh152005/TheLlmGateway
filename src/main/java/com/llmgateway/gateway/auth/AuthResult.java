package com.llmgateway.gateway.auth;

import com.llmgateway.gateway.GatewayPrincipal;
import org.springframework.http.HttpStatus;

/** Outcome of authenticating one request. Authentication never throws: it always yields one of these. */
sealed interface AuthResult {

    record Authenticated(GatewayPrincipal principal) implements AuthResult {}

    record Rejected(HttpStatus status, String type, String code, String message)
            implements AuthResult {}

    static Rejected missingKey() {
        return new Rejected(
                HttpStatus.UNAUTHORIZED,
                "invalid_request_error",
                "invalid_api_key",
                "You didn't provide an API key. Send it as: Authorization: Bearer <key>.");
    }

    static Rejected invalidKey() {
        return new Rejected(
                HttpStatus.UNAUTHORIZED,
                "invalid_request_error",
                "invalid_api_key",
                "Incorrect API key provided.");
    }

    static Rejected revoked() {
        return new Rejected(
                HttpStatus.UNAUTHORIZED,
                "invalid_request_error",
                "invalid_api_key",
                "This API key has been revoked.");
    }

    static Rejected expired() {
        return new Rejected(
                HttpStatus.UNAUTHORIZED,
                "invalid_request_error",
                "api_key_expired",
                "This API key has expired.");
    }

    static Rejected tenantSuspended() {
        return new Rejected(
                HttpStatus.FORBIDDEN,
                "permission_error",
                "tenant_suspended",
                "This account is suspended.");
    }

    /** Fail closed: if identity cannot be established, nobody gets through. */
    static Rejected unavailable() {
        return new Rejected(
                HttpStatus.SERVICE_UNAVAILABLE,
                "server_error",
                "auth_unavailable",
                "Authentication is temporarily unavailable. Please retry.");
    }
}
