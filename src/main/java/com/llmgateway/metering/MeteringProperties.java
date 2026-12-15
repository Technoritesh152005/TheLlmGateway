package com.llmgateway.metering;

import jakarta.validation.constraints.Min;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Settings of the usage pipeline (prefix "metering").
 *
 * @param queueCapacity events waiting in memory to be written to the outbox. If it is full (the
 *     database is down for a long time) new events are dropped and counted, never blocking requests
 * @param batchSize events written to Postgres per insert (batching = far fewer round trips)
 * @param flushInterval longest an event waits in memory before it is written
 * @param relay settings of the Kafka relay
 */
@Validated
@ConfigurationProperties(prefix = "metering")
public record MeteringProperties(
        @DefaultValue("10000") @Min(100) int queueCapacity,
        @DefaultValue("200") @Min(1) int batchSize,
        @DefaultValue("100ms") Duration flushInterval,
        @DefaultValue Relay relay) {

    /**
     * @param enabled false = events stay in the outbox (useful in tests without Kafka)
     * @param bootstrapServers Kafka address
     * @param topic where usage events go
     * @param batchSize outbox rows published per round
     * @param pollInterval pause when there is nothing to publish
     * @param retention published rows older than this are deleted
     */
    public record Relay(
            @DefaultValue("true") boolean enabled,
            @DefaultValue("localhost:9092") String bootstrapServers,
            @DefaultValue("usage-events") String topic,
            @DefaultValue("500") @Min(1) int batchSize,
            @DefaultValue("200ms") Duration pollInterval,
            @DefaultValue("1d") Duration retention) {}
}
