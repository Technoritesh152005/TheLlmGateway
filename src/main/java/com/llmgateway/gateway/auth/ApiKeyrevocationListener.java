package com.llmgateway.gateway.auth;

import com.llmgateway.admin.ApiKeyRevokedEvent;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Makes revocation take effect immediately on every gateway instance: once the revoking
 * transaction has COMMITTED, the key's Redis entry is deleted (Redis is shared, so one delete
 * covers all instances). Waiting for it means the admin's "revoked" response only returns after
 * the key has really stopped working. This runs on a JDBC scheduler thread, where blocking is fine.
 */
@Component
class ApiKeyRevocationListener {

    private static final Logger log = LoggerFactory.getLogger(ApiKeyRevocationListener.class);
    private static final Duration EVICT_TIMEOUT = Duration.ofSeconds(1);

    private final AuthCache cache;

    ApiKeyRevocationListener(AuthCache cache) {
        this.cache = cache;
    }

    //u here listen or subscribe on ur own cause Spring WebFlux  is not subscribes to the returned Mono for you.
    // here as it is not reactive u need to manually listen
    // block() subscribes and waits for completion.
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onApiKeyRevoked(ApiKeyRevokedEvent event) {
        try {
            cache.evict(event.keyHash()).block(EVICT_TIMEOUT);
        } catch (RuntimeException e) {
            // The revocation itself is already committed; the cache entry now simply ages out.
            log.warn(
                    "Could not evict revoked key {} from the auth cache; it expires within the TTL: {}",
                    event.keyId(),
                    e.toString());
        }
    }
}
