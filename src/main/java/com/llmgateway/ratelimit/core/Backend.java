package com.llmgateway.ratelimit.core;

import com.llmgateway.ratelimit.RateLimitDecision;
import com.llmgateway.ratelimit.RateLimitRequest;
import com.llmgateway.ratelimit.config.RateLimitProperties;
import reactor.core.publisher.Mono;

public interface Backend {

    Mono<RateLimitDecision> tryAcquire(RateLimitRequest request, RateLimitProperties.TierPolicy policy);
}
