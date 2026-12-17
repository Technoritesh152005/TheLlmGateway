package com.llmgateway.billing;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Public API of the billing module for other modules (invoicing reads usage through this, never
 * through SQL on our tables). Blocking: call it from a blocking thread.
 *
 * <p>Windows are cut by INGESTION time, not by when the request happened: usage that reaches the
 * ledger late (Kafka lag) always lands in a later window instead of being missed by a closed one.
 */
public interface UsageReader {

    /** Tenants that have usage ingested since the given moment. */
    List<UUID> tenantsWithUsageSince(Instant since);

    /** Usage of one tenant ingested in [from, to). */
    PeriodUsage usage(UUID tenantId, Instant from, Instant to);
}
