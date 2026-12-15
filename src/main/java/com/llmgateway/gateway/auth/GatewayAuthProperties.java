package com.llmgateway.gateway.auth;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * @param cacheTtl how long a resolved key is cached in Redis. This is also the worst-case time a
 *     revocation can be missed if an eviction races a concurrent cache fill (normally revocation is
 *     immediate, via eviction). A short TTL costs almost nothing: ~1 DB read per key per TTL.
 * @param negativeCacheTtl how long an UNKNOWN key hash is remembered, to absorb repeated bad keys
 */
@Validated
@ConfigurationProperties(prefix = "gateway.auth")
public record GatewayAuthProperties(
        @DefaultValue("60s") Duration cacheTtl, @DefaultValue("10s") Duration negativeCacheTtl) {

    public GatewayAuthProperties {
        if (cacheTtl.isZero() || cacheTtl.isNegative()) {
            throw new IllegalArgumentException("gateway.auth.cache-ttl must be positive");
        }
        if (negativeCacheTtl.isZero() || negativeCacheTtl.isNegative()) {
            throw new IllegalArgumentException("gateway.auth.negative-cache-ttl must be positive");
        }
    }
}
