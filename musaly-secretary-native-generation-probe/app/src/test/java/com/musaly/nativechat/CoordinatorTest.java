package com.musaly.nativechat;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
final class CoordinatorTest {
 public static void main(String[] args)throws Exception{
    var a=LocalIoCoordinator.tryAcquire();if(a==null)throw new AssertionError();
    CountDownLatch started=new CountDownLatch(1),release=new CountDownLatch(1),ended=new CountDownLatch(1);
    AtomicBoolean requested=new AtomicBoolean();
    a.submit(()->{started.countDown();try{release.await();}catch(InterruptedException e){Thread.currentThread().interrupt();}finally{ended.countDown();}return true;});
    if(!started.await(2,TimeUnit.SECONDS))throw new AssertionError();
    if(LocalIoCoordinator.tryAcquire()!=null)throw new AssertionError();
    requested.set(true);a.abandonUnsubmitted();if(LocalIoCoordinator.tryAcquire()!=null)throw new AssertionError("cancel incorrectly freed worker");
    release.countDown();if(!ended.await(2,TimeUnit.SECONDS))throw new AssertionError();
    LocalIoCoordinator.Lease b=null;
    for(int i=0;i<100 && b==null;i++){b=LocalIoCoordinator.tryAcquire();if(b==null)Thread.sleep(5);}
    if(b==null)throw new AssertionError("worker did not release on actual end");
    b.abandonUnsubmitted();System.out.println("5 coordinator exclusive/cancel/actual-end checks passed");
 }
}
