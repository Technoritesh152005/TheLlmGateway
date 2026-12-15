package com.llmgateway.ratelimit;

public record  RateLimitDecision(boolean allowed, Reason reason , long limit, long remaining, long retryAfterMillis, long resetMillis) {

    public enum Reason {
        NONE,
        KEY_RATE,
        TENANT_RATE,
        QUOTA,
        UNAVAILABLE
    }

    public static RateLimitDecision allowed(long limit,long remaining,long resetMillis){
        return new RateLimitDecision(true,Reason.NONE, limit, remaining,0,resetMillis);
    }
    public static RateLimitDecision denied(
            Reason reason, long limit, long remaining, long retryAfterMillis, long resetMillis) {
        return new RateLimitDecision(false, reason, limit, remaining, retryAfterMillis, resetMillis);
    }

    /** Allowed with no limit information (limiter disabled, or failing open). */
    public static RateLimitDecision unlimited() {
        return new RateLimitDecision(true, Reason.NONE, -1, -1, 0, 0);
    }

    /** Denied because the limiter itself is down and the fail mode is "closed". */
    public static RateLimitDecision unavailable() {
        return new RateLimitDecision(false, Reason.UNAVAILABLE, -1, -1, 1_000, 0);
    }

    public boolean hasLimit(){
        return limit>0;
    }
    public boolean denied(){
        return !allowed;
    }
    //to retyr or check the ratelimitier after particular time
    public long retryAfterSeconds() {
        return Math.max(1, (retryAfterMillis + 999) / 1000);
    }
    public long resetSeconds() {
        return (resetMillis + 999) / 1000;
    }
    public RateLimitDecision withRetryAfter(long newRetryAfterMillis) {
        return new RateLimitDecision(allowed, reason, limit, remaining, newRetryAfterMillis, resetMillis);
    }

}
