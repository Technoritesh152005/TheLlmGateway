/**
 * Routing module: decides WHICH provider serves a request and keeps the gateway working when a
 * provider fails (circuit breakers, bulkheads, fallback chains).
 *
 * <p>Public API = the types in THIS package. Sub-types are internal.
 */
package com.llmgateway.routing;

import org.springframework.modulith.ApplicationModule;
