package com.llmgateway.gateway.auth;

import com.llmgateway.admin.ApiKeyDirectory;
import com.llmgateway.admin.ApiKeyIdentity;
import com.llmgateway.gateway.GatewayPrincipal;
import com.llmgateway.shared.ApiKeyFormat;
import com.llmgateway.shared.BlockingJdbc;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/**
 * Resolves a bearer token to a {@link GatewayPrincipal}.
 *
 * <p>Lookup order, cheapest first: structural check (no I/O) → Redis → Postgres. A miss is loaded
 * "single-flight": concurrent requests for the same uncached key share ONE database read, so a
 * burst after a cache expiry or eviction cannot stampede the database.
 */
@Component
class ApiKeyAuthenticator {

    private static final Logger log = LoggerFactory.getLogger(ApiKeyAuthenticator.class);

    private final AuthCache cache;
    private final ApiKeyDirectory directory;
    private final BlockingJdbc blocking;
    private final Clock clock;
    private final ConcurrentMap<String, Mono<Optional<ApiKeyIdentity>>> inFlight =
            new ConcurrentHashMap<>();

    ApiKeyAuthenticator(
            AuthCache cache, ApiKeyDirectory directory, BlockingJdbc blocking, Clock clock) {
        this.cache = cache;
        this.directory = directory;
        this.blocking = blocking;
        this.clock = clock;
    }

    /** Never errors: any infrastructure failure becomes a 503 rejection. */
    Mono<AuthResult> authenticate(String token) {
        if (!ApiKeyFormat.isWellFormed(token)) {
            // Rejected without any cache or database access: garbage tokens cost almost nothing.
            return Mono.just(AuthResult.invalidKey());
        }
        String keyHash = ApiKeyFormat.sha256Hex(token);
        //checks cache first
        return resolve(keyHash)
                .map(found -> evaluate(found, clock.instant()))
                .onErrorResume(
                        e -> {
                            log.error("API key lookup failed; rejecting request", e);
                            return Mono.just(AuthResult.unavailable());
                        });
    }

    private Mono<Optional<ApiKeyIdentity>> resolve(String keyHash) {
        return cache.get(keyHash).switchIfEmpty(Mono.defer(() -> loadOnce(keyHash)));
    }

    private Mono<Optional<ApiKeyIdentity>> loadOnce(String keyHash) {
        return inFlight.computeIfAbsent(
                keyHash,
                hash -> load(hash).doFinally(signal -> inFlight.remove(hash)).cache());
    }

    private Mono<Optional<ApiKeyIdentity>> load(String keyHash) {
        return blocking
                .call(() -> directory.findByHash(keyHash))
                .flatMap(found -> cache.put(keyHash, found).thenReturn(found));
    }

    private static AuthResult evaluate(Optional<ApiKeyIdentity> found, Instant now) {
        if (found.isEmpty()) {
            return AuthResult.invalidKey();
        }
        ApiKeyIdentity identity = found.get();
        if (identity.revoked()) {
            return AuthResult.revoked();
        }
        // Expiry is checked against the clock on every request, never baked into the cache TTL.
        if (identity.expiresAt() != null && !identity.expiresAt().isAfter(now)) {
            return AuthResult.expired();
        }
        if (identity.tenantSuspended()) {
            return AuthResult.tenantSuspended();
        }
        return new AuthResult.Authenticated(
                new GatewayPrincipal(identity.tenantId(), identity.keyId(), identity.tier()));
    }
}
