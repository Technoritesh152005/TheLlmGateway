package com.llmgateway.routing;

import com.llmgateway.ratelimit.RateLimiter;
import com.llmgateway.shared.RateLimitTier;

//it keeps context of record
public record RoutingContext (
       RateLimitTier tier , boolean allowFallback , RouteTrace trace
) {
}
