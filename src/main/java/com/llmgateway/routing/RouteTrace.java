package com.llmgateway.routing;

import java.util.concurrent.atomic.AtomicInteger;

public final class RouteTrace {

    private volatile String servedBy ;
    private final AtomicInteger attempts = new AtomicInteger();

    public void attempted(){
        attempts.incrementAndGet();
    }
    //called by the route which model serves
    public void servedBy(String providerId){
       this.servedBy = providerId;
    }
    public String servedBy(){
        return servedBy;
    }
    public int attempts(){
        return attempts.get();
    }
    //tells us whether for this request we tried fallback
    public boolean fallback(){
        return attempts.get()>1;
    }
}
