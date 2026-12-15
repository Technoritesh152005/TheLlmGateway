package com.llmgateway.ratelimit.core;

import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

final class BackendCircuit {



    public enum Permit{
        //circuit closed->call redis,
        CALL,
        //cooldown over. test by calling ewid]
        INVESTIGATE,
        SKIP
    }

    //how much time to wait until to close the circuit
    private final AtomicLong openUntilNanos = new AtomicLong(0); // 0 = closed
    private final LongSupplier nanoClock;
    private final long cooldownNanos;

    BackendCircuit(LongSupplier nanoClock, long cooldownNanos) {
        this.nanoClock = nanoClock;
        this.cooldownNanos = cooldownNanos;
    }

    Permit acquire(){
        long openUntilTime = openUntilNanos.get();
        //means closed
        if(openUntilTime==0){
            return Permit.CALL;
        }
        long now = nanoClock.getAsLong();
        if(now-openUntilTime < 0){
            return Permit.SKIP;
        }

        return openUntilNanos.compareAndSet(openUntilTime, nonZero(now + cooldownNanos)) ? Permit.INVESTIGATE : Permit.SKIP;
    }

    //
    void onSuccess(Permit permit){
        if(permit == Permit.INVESTIGATE){
            openUntilNanos.set(0);
        }
    }
    boolean isOpen() {
        return openUntilNanos.get() != 0;
    }

    private static long nonZero(long value) {
        return value == 0 ? 1 : value; // 0 is reserved for "closed"
    }
    /** The Redis call failed or timed out: (re)open the circuit for one cooldown. */
    void onFailure() {
        openUntilNanos.set(nonZero(nanoClock.getAsLong() + cooldownNanos));
    }

}
