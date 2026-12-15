package com.llmgateway.ratelimit.core;

import com.llmgateway.ratelimit.RateLimitDecision;
import com.llmgateway.ratelimit.RateLimitRequest;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

//it avoids calling redis and stores rejection of retry rate limiting so that it dont retry
final class DenyCache {

    private static final long MIN_WAIT_MILLIS = 20;
    private static final long SAFETY_MARGIN_MILLIS = 10;
    private static final int MAX_ENTRIES = 50_000;
    private static final long NANOS_PER_MILLI = 1_000_000L;

    private record Denial(long untilNanos, RateLimitDecision decision){

    }
    //this keeps key and their how much to wait and response of error we got
    ConcurrentHashMap<String,Denial> denials = new ConcurrentHashMap<>();
    private final LongSupplier nancClock;
    DenyCache(LongSupplier nancClock){
        this.nancClock = nancClock;
    }

    //this method checks before calling the redias that for this api key or tenant id should we wait as it may be under retry time
    Optional<RateLimitDecision> checkfor(RateLimitRequest request){
        if(denials.isEmpty()){
            return Optional.empty();
        }
        long now = nancClock.getAsLong();
        for(String id: denials.keySet()){
            Denial denial = denials.get(id);
            //may be its object stored is null or no entry for that key
            if(denial == null){
                continue;
            }
            long remainingNanos = denial.untilNanos - now;
            //if -ve means passed so remove that entry
            if(remainingNanos <=0){
                denials.remove(id, denial);
                continue;
            }
            //if not expired
            long retryAfter = (remainingNanos + NANOS_PER_MILLI-1)/NANOS_PER_MILLI;
            return Optional.of(denial.decision.withRetryAfter(retryAfter));
        }
        return  Optional.empty();
    }

    //this method is called after calling redis to save in local memory for remembering th rate limiting rejection
    void remember(RateLimitRequest request, RateLimitDecision decision){
        //now rate limiting can be based on api or tenant or quota. sp pass reaspn als which
        String id = idsFor(request,decision.reason());
        //if thw waiting time is below 20 millis we dont store it cause margin rakhna padta hai. tabtalk refil hojayega
        if(id == null || decision.retryAfterMillis() <= MIN_WAIT_MILLIS){
            return ;
        }
        long now = nancClock.getAsLong();
        //before putting check if size exceeds max-> if yes remove those keys or entry who have expired. else still not cleared clear all the entries
        if (denials.size() >= MAX_ENTRIES) {
            denials.entrySet().removeIf(entry -> entry.getValue().untilNanos() - now <= 0);
            if (denials.size() >= MAX_ENTRIES) {
                denials.clear(); // still too many (an attack?): start over rather than grow
            }
        }
        long remainMillis = decision.retryAfterMillis()-SAFETY_MARGIN_MILLIS;
        denials.put(id, new Denial(now+remainMillis*NANOS_PER_MILLI,decision));

    }
    String idsFor(RateLimitRequest req , RateLimitDecision.Reason reason){
        return switch (reason){
            case KEY_RATE -> "k"+ req.keyId();
            case TENANT_RATE -> "t:" + req.tenantId();
            case QUOTA -> "q:" + req.tenantId();
            default -> null; // NONE and UNAVAILABLE are never remembered
        };
    }
    private static String[] idsFor(RateLimitRequest request) {
        return new String[] {"k:" + request.keyId(), "t:" + request.tenantId(), "q:" + request.tenantId()};
    }
    int size() {
        return denials.size();
    }



}
