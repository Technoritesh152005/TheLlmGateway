package com.llmgateway.payment.core;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import java.math.BigDecimal;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Payment settings (prefix "payment").
 *
 * @param provider which provider adapter is active: "fake" (default) or later "razorpay"
 * @param fx how US-dollar usage costs become the charged currency
 * @param invoicing when and how invoices are made
 */
@Validated
@ConfigurationProperties(prefix = "payment")
public record PaymentProperties(
        @DefaultValue("fake") String provider,
        @DefaultValue @Valid Fx fx,
        @DefaultValue @Valid Invoicing invoicing,
        @DefaultValue @Valid Fake fake) {

    /**
     * @param currency the currency that is charged (Razorpay charges in INR)
     * @param rate units of that currency per 1 US dollar. A FIXED configured rate on purpose: it is
     *     stored on every invoice, so the amount never changes after issue. Update it regularly.
     */
    public record Fx(
            @DefaultValue("INR") String currency, @DefaultValue("83.00") @DecimalMin("0.000001") BigDecimal rate) {}

    /**
     * @param minimumChargeMinor smaller invoices are not issued; the usage carries over to the next window
     * @param dueIn time to pay an invoice
     * @param grace extra time after the due date before the tenant is suspended
     * @param lookback how far back the first invoice of a tenant may reach
     * @param cutOffDelay windows end this long before "now", so usage still travelling through Kafka is not cut off
     */
    public record Invoicing(
            //minimum it must have 1rs charge
            @DefaultValue("100") @Min(1) long minimumChargeMinor,
            @DefaultValue("7d") Duration dueIn,
            //additional time after payment deadline which can trigger for account deletion
            @DefaultValue("3d") Duration grace,
            @DefaultValue("62d") Duration lookback,
            //when billing schediler starts there may be change that some events r in kafka. so to prevent this we take or reduce window of billing by 10 min from end side
            @DefaultValue("10m") Duration cutOffDelay) {}

    /** Settings of the fake provider (tests and demos). */
    public record Fake(@DefaultValue("fake-webhook-secret") String webhookSecret) {}
}
