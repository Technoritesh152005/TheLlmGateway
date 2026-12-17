/**
 * Metering module: finds out how many tokens each request used (also for streams and aborted
 * requests) and records one usage event per request in a Postgres outbox, which a relay publishes to
 * Kafka. Billing reads those events.
 *
 * <p>Public API = the types in THIS package. Sub-packages are internal.
 */
@ApplicationModule(displayName = "Metering", allowedDependencies = {"provider", "shared"})
package com.llmgateway.metering;

import org.springframework.modulith.ApplicationModule;
