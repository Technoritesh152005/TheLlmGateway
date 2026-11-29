package com.llmgateway.ratelimit;

import reactor.core.publisher.Mono;

public interface RateLimiter {

    Mono<RateLimitDecision> tryAcquire(RateLimitRequest request);
}
