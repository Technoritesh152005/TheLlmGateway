package com.llmgateway.gateway;

import com.llmgateway.shared.RateLimitTier;
import java.util.Optional;
import java.util.UUID;
import org.springframework.web.server.ServerWebExchange;

/**
 * The authenticated caller of a {@code /v1/**} request. Placed on the exchange by the auth filter;
 * downstream modules (rate limiting, routing, billing) read it from here.
 */
public record GatewayPrincipal(UUID tenantId, UUID keyId, RateLimitTier tier) {

    public static final String ATTRIBUTE = GatewayPrincipal.class.getName();

    public static Optional<GatewayPrincipal> from(ServerWebExchange exchange) {
        return Optional.ofNullable(exchange.<GatewayPrincipal>getAttribute(ATTRIBUTE));
    }
}
