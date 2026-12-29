package com.musaly.nativechat;

import java.util.Objects;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Shared exclusive worker. Authoritative completion belongs only to coordinator.
 * Release lease AFTER operation ends, BEFORE completion observation is published.
 * Cancellation of an observer is never an acknowledgement of worker termination. */
final class LocalIoCoordinator {
    private final AtomicReference<Lease> active=new AtomicReference<>();
    private final Executor worker;
    private static final LocalIoCoordinator GLOBAL=new LocalIoCoordinator(Executors.newSingleThreadExecutor(r->{
        Thread t=new Thread(r,"musaly-local-io");t.setDaemon(true);return t;
    }));
    // Package-local construction is only used for isolated rejection fixtures.
    LocalIoCoordinator(Executor worker){this.worker=Objects.requireNonNull(worker);}
    final class Lease {
        private Lease(){}
        private final AtomicBoolean submitted=new AtomicBoolean();
        <T> CompletionObservation<T> submit(Callable<T> op){
            Objects.requireNonNull(op);
            if(active.get()!=this||!submitted.compareAndSet(false,true))throw new IllegalStateException("INVALID_LEASE");
            final CompletableFuture<T> authority=new CompletableFuture<>();
            try{
                worker.execute(()->{
                    T value=null;Throwable failure=null;
                    try{value=op.call();}
                    catch(Throwable fault){failure=new IllegalStateException("WORKER_FAILED");}
                    finally{active.compareAndSet(this,null);}
                    if(failure==null)authority.complete(value);else authority.completeExceptionally(failure);
                });
            }catch(RuntimeException rejected){
                // Executor contract: rejected submit never starts task.
                active.compareAndSet(this,null);
                authority.completeExceptionally(new IllegalStateException("WORKER_REJECTED"));
            }
            return new CompletionObservation<>(authority);
        }
        // Setup failure only; cannot release an already submitted task.
        void abandonUnsubmitted(){if(submitted.compareAndSet(false,true))active.compareAndSet(this,null);}
    }
    static Lease tryAcquire(){return GLOBAL.acquire();}
    Lease acquire(){Lease v=new Lease();return active.compareAndSet(null,v)?v:null;}
}
