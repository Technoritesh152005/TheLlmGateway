package com.llmgateway.gateway.auth;

import com.llmgateway.admin.ApiKeyIdentity;
import com.llmgateway.shared.RateLimitTier;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Compact, versionless text encoding for cached identities (the version lives in the Redis key
 * prefix). A delimited string keeps the hot path allocation-light and free of serialisation
 * libraries.
 *
 * <pre>
 *   K|keyId|tenantId|TIER|revoked(0/1)|suspended(0/1)|expiresEpochMillis(0 = never)
 *   U                                  (key hash is known NOT to exist)
 * </pre>
 */
final class CacheCodec {

    private static final String UNKNOWN = "U";
    private static final String KNOWN = "K";
    private static final int FIELD_COUNT = 7;

    private CacheCodec() {}

    static String encode(Optional<ApiKeyIdentity> value) {
        if (value.isEmpty()) {
            return UNKNOWN;
        }
        ApiKeyIdentity id = value.get();
        return String.join(
                "|",
                KNOWN,
                id.keyId().toString(),
                id.tenantId().toString(),
                id.tier().name(),
                id.revoked() ? "1" : "0",
                id.tenantSuspended() ? "1" : "0",
                id.expiresAt() == null ? "0" : Long.toString(id.expiresAt().toEpochMilli()));
    }

    /**
     * @return the identity, or empty for the "known not to exist" marker
     * @throws IllegalArgumentException if the entry is malformed (callers treat that as a cache miss)
     */
    static Optional<ApiKeyIdentity> decode(String raw) {
        if (UNKNOWN.equals(raw)) {
            return Optional.empty();
        }
        String[] f = raw.split("\\|", -1);
        if (f.length != FIELD_COUNT || !KNOWN.equals(f[0])) {
            throw new IllegalArgumentException("unrecognised cache entry");
        }
        try {
            long expiresMillis = Long.parseLong(f[6]);
            return Optional.of(
                    new ApiKeyIdentity(
                            UUID.fromString(f[1]),
                            UUID.fromString(f[2]),
                            RateLimitTier.valueOf(f[3]),
                            flag(f[4]),
                            flag(f[5]),
                            expiresMillis == 0 ? null : Instant.ofEpochMilli(expiresMillis)));
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("corrupt cache entry", e);
        }
    }

    private static boolean flag(String value) {
        return switch (value) {
            case "1" -> true;
            case "0" -> false;
            default -> throw new IllegalArgumentException("bad flag: " + value);
        };
    }
}
