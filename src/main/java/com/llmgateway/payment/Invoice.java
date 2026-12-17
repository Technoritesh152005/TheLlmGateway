package com.llmgateway.payment;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * A bill for one tenant and one usage window.
 *
 * @param usageCostMicros the cost from the usage ledger, in millionths of a US dollar
 * @param fxRate charge currency per 1 USD, FIXED when the invoice was issued (so it never changes later)
 * @param currency the currency actually charged
 * @param amountMinor the amount charged in minor units (paise for INR): integers, never floating point money
 */
public record Invoice(
        UUID id,
        UUID tenantId,
        Instant periodStart,
        Instant periodEnd,
        long requests,
        long totalTokens,
        long usageCostMicros,
        BigDecimal fxRate,
        String currency,
        long amountMinor,
        InvoiceStatus status,
        Instant issuedAt,
        Instant dueAt,
        Instant paidAt) {}
