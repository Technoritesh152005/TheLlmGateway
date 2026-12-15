package com.llmgateway.ratelimit.core;

import com.llmgateway.ratelimit.RateLimitDecision;
import com.llmgateway.ratelimit.RateLimitRequest;
import com.llmgateway.ratelimit.config.RateLimitProperties;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import reactor.core.publisher.Mono;

import java.time.Clock;
import java.util.List;
import java.util.Locale;

public class RedisBackend implements Backend{

    private static final long SECONDS_PER_DAY = 86400;

    //format of script running in redi
    private final DefaultRedisScript<List> script;
    //this commn with redis
    private final ReactiveStringRedisTemplate redis;
    private final Clock clock;

    public RedisBackend(DefaultRedisScript<List> script, ReactiveStringRedisTemplate redis, Clock clock) {
        this.redis = redis;
        this.clock = clock;
        this.script = new DefaultRedisScript<>();
        this.script.setLocation(new ClassPathResource("ratelimit/token-bucket.lua"));
        //returns a list of values
        this.script.setResultType(List.class);
    }


    //this checks against redis server whether u can implement by giving decisoion
    @Override
    public Mono<RateLimitDecision> tryAcquire(RateLimitRequest request, RateLimitProperties.TierPolicy policy) {
    long epochSecond = clock.instant().getEpochSecond();
    List<String> keys = buildKeys(request,epochSecond/SECONDS_PER_DAY);
    //build args which helps determine and take decison and returns list of objects
        List<String> args = argsForLua(policy, SECONDS_PER_DAY - (epochSecond % SECONDS_PER_DAY));
        return redis.execute(script,keys,args).next().map(result->takeDecision((List<Object>) result));
    }

    //build the key so that u can search in redis
    List<String> buildKeys(RateLimitRequest req , long epochDay){
        String tag = "{"+req.tenantId()+"}";
        return List.of(
                "gw:rl:v1:" + tag + ":k:" + req.keyId(), // the API key's bucket
                "gw:rl:v1:" + tag + ":t", // the tenant's bucket
                "gw:rl:v1:" + tag + ":q:" + epochDay);// today's quota counter

    }

    //thyese gives args of list means lua needs api burst time , refil per sec and many more info for condition to run on redis
    static List<String> argsForLua(RateLimitProperties.TierPolicy policy,long secondsUntilQuotaReset){
        return List.of(
                Integer.toString(policy.key().burstTime()),
                decimal(policy.key().refilPerSecond()),
                Integer.toString(policy.tenant().burstTime()),
                decimal(policy.tenant().refilPerSecond()),
                "1", // cost of one request
                Long.toString(policy.dailyQuota()),
                Long.toString(secondsUntilQuotaReset)
        );
    }

    private static String decimal(double value) {
        return String.format(Locale.ROOT, "%.12f", value);
    }

    //lua returns answer in list
//    and decison takes here

    static RateLimitDecision takeDecision(List<Object> r){
        boolean allowed = number(r,0) == 1;
        long limit = number(r,2);
        long remaining = number(r,3);
        long retryAfterMillis = number(r,4);
        long resetMillis = number(r,5);
        if(allowed){
            return RateLimitDecision.allowed(limit,remaining,resetMillis);
        }
        //now against multiple sub cases give the case of decision
        RateLimitDecision.Reason reason = switch((int) number(r,1)){
            case 1 -> RateLimitDecision.Reason.KEY_RATE;
            case 2 -> RateLimitDecision.Reason.TENANT_RATE;
            case 3 -> RateLimitDecision.Reason.QUOTA;
            default -> throw new IllegalStateException("unexpected rate-limit script answer: " + r);
        };
        return RateLimitDecision.denied(reason,limit,remaining,retryAfterMillis,resetMillis);
    }
    //cast the number from object to number to compare
    private static long number(List<Object> list, int index) {
        return ((Number) list.get(index)).longValue();
    }
}
