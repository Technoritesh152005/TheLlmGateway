package com.llmgateway.ratelimit;

import com.llmgateway.shared.RateLimitTier;

import java.util.UUID;

public record RateLimitRequest(UUID tenantId, UUID keyId, RateLimitTier tier) {

}