package com.musaly.nativechat;
import java.util.concurrent.*;
import java.util.function.BiConsumer;

/** Read-only access to authoritative worker completion. Callers cannot resolve,
 * cancel, obtrude, or otherwise mutate the owned completion. Copies are independent. */
public final class CompletionObservation<T> {
    private final CompletableFuture<T> owned;
    CompletionObservation(CompletableFuture<T> owned){this.owned=owned;}
    static <T> CompletionObservation<T> completed(T value){
        return new CompletionObservation<>(CompletableFuture.completedFuture(value));
    }
    public T await(long timeout,TimeUnit unit)throws InterruptedException,ExecutionException,TimeoutException{
        return owned.get(timeout,unit);
    }
    public boolean isDone(){return owned.isDone();}
    public void onComplete(BiConsumer<? super T,? super Throwable> callback){owned.whenComplete(callback);}
    /** Cancel/complete this copy all you like; worker/lease remains unchanged. */
    public CompletableFuture<T> independentCopy(){
        CompletableFuture<T> view=new CompletableFuture<>();
        owned.whenComplete((value,error)->{if(error==null)view.complete(value);else view.completeExceptionally(error);});
        return view;
    }
}
