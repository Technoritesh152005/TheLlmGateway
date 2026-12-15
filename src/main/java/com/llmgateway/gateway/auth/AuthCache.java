package com.llmgateway.gateway.auth;

import com.llmgateway.admin.ApiKeyIdentity;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/**
 * Redis cache-aside for key lookups, shared by every gateway instance.
 *
 * <p>The cache is purely an optimisation, so it FAILS OPEN: any Redis error is logged, counted and
 * treated as a miss (reads) or ignored (writes). Redis being down makes authentication slower
 * (every request hits Postgres), never wrong or unavailable.
 */
@Component
class AuthCache {

    private static final Logger log = LoggerFactory.getLogger(AuthCache.class);
    private static final String KEY_PREFIX = "gw:auth:v1:";

    private final ReactiveStringRedisTemplate redis;
    private final GatewayAuthProperties properties;
    private final Counter hits;
    private final Counter negativeHits;
    private final Counter misses;
    private final Counter errors;

    AuthCache(
            ReactiveStringRedisTemplate redis, GatewayAuthProperties properties, MeterRegistry registry) {
        this.redis = redis;
        this.properties = properties;
        this.hits = counter(registry, "hit");
        this.negativeHits = counter(registry, "negative_hit");
        this.misses = counter(registry, "miss");
        this.errors = counter(registry, "error");
    }

    /**
     * @return empty Mono on a miss (or Redis trouble); otherwise the cached answer, where an empty
     *     Optional means "this key hash is known not to exist"
     */
    Mono<Optional<ApiKeyIdentity>> get(String keyHash) {
        return redis
                .opsForValue()
                .get(KEY_PREFIX + keyHash)
                .flatMap(
                        raw -> {
                            try {
                                Optional<ApiKeyIdentity> decoded = CacheCodec.decode(raw);
                                (decoded.isPresent() ? hits : negativeHits).increment();
                                return Mono.just(decoded);
                            } catch (IllegalArgumentException e) {
                                log.warn("Ignoring unreadable auth cache entry");
                                return Mono.empty();
                            }
                        })
                .switchIfEmpty(
                        Mono.defer(
                                () -> {
                                    misses.increment();
                                    return Mono.empty();
                                }))
                .onErrorResume(
                        e -> {
                            errors.increment();
                            log.warn("Auth cache read failed, falling back to database: {}", e.toString());
                            return Mono.empty();
                        });
    }

    Mono<Void> put(String keyHash, Optional<ApiKeyIdentity> value) {
        Duration ttl = jittered(value.isPresent() ? properties.cacheTtl() : properties.negativeCacheTtl());
        return redis
                .opsForValue()
                .set(KEY_PREFIX + keyHash, CacheCodec.encode(value), ttl)
                .onErrorResume(

                        e -> {
                            errors.increment();
                            log.warn("Auth cache write failed: {}", e.toString());
                            return Mono.empty();
                        })
                .then();
    }

    Mono<Void> evict(String keyHash) {
        return redis
                .delete(KEY_PREFIX + keyHash)
                .onErrorResume(
                        e -> {
                            errors.increment();
                            log.warn("Auth cache eviction failed (entry expires within the TTL): {}", e.toString());
                            return Mono.empty();
                        })
                .then();
    }

    /** Up to +10% random extra, so keys cached together do not all expire in the same instant. */
    private static Duration jittered(Duration ttl) {
        long millis = ttl.toMillis();
        return Duration.ofMillis(millis + ThreadLocalRandom.current().nextLong(millis / 10 + 1));
    }

    private static Counter counter(MeterRegistry registry, String result) {
        return Counter.builder("gateway.auth.cache")
                .description("Gateway API key cache lookups by outcome")
                .tag("result", result)
                .register(registry);
    }
}
