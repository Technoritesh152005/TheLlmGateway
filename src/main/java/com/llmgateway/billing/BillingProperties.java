package com.llmgateway.billing;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;
import java.util.List;

@Validated
@ConfigurationProperties(prefix = "billing")
public record BillingProperties (
        @DefaultValue Consumer consumer,
        @DefaultValue("1") int priceVersion,
        @DefaultValue List<Price> prices
){
    public record Consumer(
            @DefaultValue("true") boolean enabled,
            @DefaultValue("localhost:9092") String bootstrapServers,
            @DefaultValue("usage-events") String topic,
            @DefaultValue("billing") String groupId,
            @DefaultValue("500ms") Duration pollTimeout,
            @DefaultValue("500") @Min(1) int maxPollRecords){}

    public record Price(String modelPrefix,double inputPerMillion, double outputPerMillion){}
}
