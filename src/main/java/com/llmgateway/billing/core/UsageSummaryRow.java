package com.llmgateway.billing.core;

import java.time.LocalDate;

/** One line of a tenant's usage report: a day, a provider, a model and the totals. */
record UsageSummaryRow(
        LocalDate day,
        String provider,
        String model,
        long requests,
        long promptTokens,
        long completionTokens,
        long costMicros,
        double costUsd) {}
