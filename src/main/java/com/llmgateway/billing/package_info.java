/**
 * Billing module: reads usage events from Kafka (idempotently), prices them and keeps the usage
 * ledger. It also serves per-tenant usage and cost for the dashboard.
 */
package com.llmgateway.billing;

import org.springframework.modulith.ApplicationModule;
