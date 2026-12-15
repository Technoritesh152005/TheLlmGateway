package com.llmgateway.routing;

import com.llmgateway.shared.RateLimitTier;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.lang.annotation.Target;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Validated
@ConfigurationProperties(prefix = "routing")
public record RoutingProperties(

        @DefaultValue("3") @Min(1) @Max(10) int maxAttempts,
        @DefaultValue({"FREE", "PRO", "ENTERPRISE"}) Set<RateLimitTier> fallbackTiers,
        @DefaultValue Map<String, @Valid Route> routes,
        @DefaultValue @Valid Resilience resilience) {

    // u have option to choose provider usage algo
    public enum Strategy{
        PRIORITY,
        ROUND_ROBIN , //(load baclancing)
        LOWEST_LATENCY,
        LOWEST_COST

    }

    // provider with route must have this strategy and
    public record Route(
   @DefaultValue("priority") Strategy strategy,
   @NotEmpty List<@Valid TargetConfig> targets
    ){

    }

    public record TargetConfig(
            @NotBlank @Pattern(regexp = "[a-z0-9-]+/.+", message = "must look like provider/model") String target,
            @DefaultValue("0") @PositiveOrZero double costPerMillionTokens
    ){

    }

    public record Resilience(
            //defines how much perc if gone this is failure raye f that providr
            @DefaultValue("50") @Min(1) @Max(100) int failureRateThreshold,
            //sliding window of 20 calls only investigation is done
            @DefaultValue("20") @Min(2) int slidingWindowSize,
            // min this call must be done to have a change n circuit breaker
            @DefaultValue("10") @Min(1) int minimumCalls,
            //when open wait this 20s
            @DefaultValue("20s") Duration openStateWait,
            //only 3 test cases call allowe  when after recovered froim failure recovery time
            @DefaultValue("3") @Min(1) int halfOpenCalls,
            //max 200 req/provider concurrent only
            @DefaultValue("200") @Min(1) int maxConcurrentCallsPerProvider
    ){}

}

