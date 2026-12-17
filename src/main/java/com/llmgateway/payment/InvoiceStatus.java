package com.llmgateway.payment;

/** Life of an invoice. OPEN -> PAID, or OPEN -> FAILED -> (retry) -> PAID. VOID = cancelled. */
public enum InvoiceStatus {
    /** Issued, waiting for payment. */
    OPEN,
    PAID,
    /** The last payment attempt failed; it can be retried. */
    FAILED,
    VOID
}
