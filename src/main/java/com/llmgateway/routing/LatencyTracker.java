package com.llmgateway.routing;

import org.springframework.stereotype.Component;

import java.util.OptionalDouble;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class LatencyTracker {

    private static final double WEIGHT_OF_NEW = 0.2;

    //this maintain average running response of latency of each provider
    private final ConcurrentHashMap<String,Double> averages = new ConcurrentHashMap<>();

    //maps or calculate the average of provider

    void record(String provider, Double millis){
        averages.merge(provider,millis , (old,now)-> old * (1-WEIGHT_OF_NEW) + now * WEIGHT_OF_NEW);
    }

    OptionalDouble average(String providerid){
        Double average = averages.get(providerid);
        return  average == null? OptionalDouble.empty(): OptionalDouble.of(average);
    }
}
