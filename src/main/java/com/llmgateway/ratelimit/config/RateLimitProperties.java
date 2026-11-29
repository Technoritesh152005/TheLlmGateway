package com.llmgateway.ratelimit.config;

import com.llmgateway.shared.RateLimitTier;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;
import java.util.EnumSet;
import java.util.Map;

public record RateLimitProperties(

        @DefaultValue("true") boolean enabled,
        @DefaultValue("redis") BackendTyoe backend,
        @DefaultValue("local") FailMode failmode,
        //max time gateway waits from redis response
        @DefaultValue("100ms")Duration redisTimeout,
        @DefaultValue("5s")Duration redisCooldown,
        Map<RateLimitTier, @Valid TierPolicy> tiers
        ) {

    public enum BackendType{
        REDIS,
        MEMORY
    }
    //if redis way u have 3 approach on what to do
    public enum FailMode{
        LOCAL,
        //allow all request, prioritize availabilty
        OPEN,
        CLOSED
    }

    //this tells how much is ur key limit and also how many minute how many tokens does it fill ur bucket
//    bt means max tokens a bucket can hold
    public record Limit(@Min(1) int requestPerMinute, @Min(1) int burstTime){
        public double refilPerSecond(){
            return requestPerMinute/60.0;
        }
    }
    //this stores predefined data for rate limiting in props file
    public record TierPolicy(@Valid Limit key , @Valid Limit tenant, @Min(1)long dailyQuota){}

    //it checks whether all tier fo rate limit properties have been configured
    /** Fail at startup (not at the first request) if any plan has no limits. */
    public RateLimitProperties {
        if (tiers == null || !tiers.keySet().containsAll(EnumSet.allOf(RateLimitTier.class))) {
            throw new IllegalStateException(
                    "ratelimit.tiers must define limits for every tier: "
                            + EnumSet.allOf(RateLimitTier.class)
                            + " (found: "
                            + (tiers == null ? "none" : tiers.keySet())
                            + ")");
        }
        for (TierPolicy policy : tiers.values()) {
            if (policy == null || policy.key() == null || policy.tenant() == null) {
                throw new IllegalStateException("every ratelimit tier needs both 'key' and 'tenant' limits");
            }
        }
    }

    // a free,paid or whatever for that policy obj is returned
    public TierPolicy policyFor(RateLimitTier tier){
        return tiers.get(tier);
    }
}
