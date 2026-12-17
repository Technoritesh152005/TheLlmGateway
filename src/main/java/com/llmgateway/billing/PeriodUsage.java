package com.llmgateway.billing;

import java.time.Instant;
import java.util.UUID;

/** What one tenant used and what it cost, for usage INGESTED in [from, to). */
public record PeriodUsage(
        UUID tenantId,
        Instant from,
        Instant to,
        long requests,
        long totalTokens,
        long costMicros) {}
