package com.llmgateway.metering;

import java.time.Instant;
import java.util.UUID;

/**
 * One request's usage: the unit of billing and analytics.
 *
 * @param eventId the gateway request id. It is the IDEMPOTENCY KEY: billing stores one ledger row per
 *     eventId, so a replayed Kafka message can never charge twice
 * @param outcome SUCCESS, ERROR (failed, maybe after some tokens) or CANCELLED (the caller aborted)
 * @param ttftMillis time to the first token (streams) or the whole call (normal answers)
 */

//basiaclly its a data which is passed to kafka and in a particular format and later decoding it back
public record UsageEvent(
        String eventId,
        UUID tenantId,
        UUID keyId,
        String provider,
        String model,
        long promptTokens,
        long completionTokens,
        boolean estimated,
        Outcome outcome,
        boolean streaming,
        long ttftMillis,
        long latencyMillis,
        int attempts,
        Instant occurredAt) {

    public enum Outcome {
        SUCCESS,
        ERROR,
        CANCELLED
    }

    private static final String VERSION = "v1";
    private static final int FIELDS = 15;

    public long totalTokens() {
        return promptTokens + completionTokens;
    }

//    does convert in string so that these string is send to kafka
    public String encode() {
        return String.join(
                "|",
                VERSION,
                clean(eventId),
                tenantId.toString(),
                keyId.toString(),
                clean(provider),
                clean(model),
                Long.toString(promptTokens),
                Long.toString(completionTokens),
                estimated ? "1" : "0",
                outcome.name(),
                streaming ? "1" : "0",
                Long.toString(ttftMillis),
                Long.toString(latencyMillis),
                Integer.toString(attempts),
                Long.toString(occurredAt.toEpochMilli()));
    }
    private static String clean(String value) {
        return value == null ? "" : value.replace('|', '_').replace('\n', '_').replace('\r', '_');
    }

    //it is the decode part from kafka text
    /** @throws IllegalArgumentException if the text is not a valid v1 event */
    public static UsageEvent decode(String text) {
        String[] f = text.split("\\|", -1);
        if (f.length != FIELDS || !VERSION.equals(f[0])) {
            throw new IllegalArgumentException("not a v1 usage event");
        }
        try {
            return new UsageEvent(
                    f[1],
                    UUID.fromString(f[2]),
                    UUID.fromString(f[3]),
                    f[4],
                    f[5],
                    Long.parseLong(f[6]),
                    Long.parseLong(f[7]),
                    flag(f[8]),
                    Outcome.valueOf(f[9]),
                    flag(f[10]),
                    Long.parseLong(f[11]),
                    Long.parseLong(f[12]),
                    Integer.parseInt(f[13]),
                    Instant.ofEpochMilli(Long.parseLong(f[14])));
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("corrupt usage event", e);
        }
    }


    private static boolean flag(String value) {
        return switch (value) {
            case "1" -> true;
            case "0" -> false;
            default -> throw new IllegalArgumentException("bad flag " + value);
        };
    }
}
