package com.llmgateway.metering;

//stores the usage event. further can be used by bg worker to push this event from outbox in kafka
public interface UsageRecorder (
){
    void record(UsageEvent event);
}
