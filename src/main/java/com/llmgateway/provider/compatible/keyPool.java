package com.llmgateway.provider.compatible;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.LongSupplier;

/*Manages multiple keys of one provider*/
final class keyPool {

    private final List<String> keys;
    private final AtomicInteger cursor = new AtomicInteger();
    //maintains track that which keys reset when
    private final ConcurrentHashMap<String,Long> restingUntilNanos = new ConcurrentHashMap<>();
    private final LongSupplier nancClock;
    private final long cooldownNanos;

    public keyPool(List<String> keys, LongSupplier nancClock, Duration cooldownNanos) {
        this.keys = keys;
        this.nancClock = nancClock;
        this.cooldownNanos = cooldownNanos.toNanos();
    }

    //returns correct key after computation
    public  String next(){
        if(keys.isEmpty()){
            return "";
        }
        long now = nancClock.getAsLong();
        String soonest = null;
        long soonestUntil = Long.MAX_VALUE;
        for(int i = 0 ; i < keys.size(); i++){
            //this ensure each key is within the range in round robin way
//            if req 0 gives 0 then incr later 1 and it floor upto range only
            String key = keys.get(Math.floorMod(cursor.getAndIncrement(), keys.size()));
            long until = restingUntilNanos.getOrDefault(key,0L);
            //the reset time has been passe
            if(until - now <0)return key;
            //if time not found or not passed we store these key
            if(until < soonestUntil){
                soonestUntil = until;
                soonest = key;
            }
        }
        //it can also return key which have not cooldowned
        return soonest;
    }
    //puts in cooldown if particular api key gets some chatka
    public void rest(String key){
        restingUntilNanos.put(key,nancClock.getAsLong()+ cooldownNanos);
    }

    //return api key size
    public int size(){
        return keys.size();
    }
}
