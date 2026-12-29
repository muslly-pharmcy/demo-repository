package com.musaly.nativechat;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
final class ObservationTest{
 static int n;static void ok(boolean b){if(!b)throw new AssertionError();n++;}
 public static void main(String[]args)throws Exception{
    ExecutorService executor=Executors.newSingleThreadExecutor();
    try{
       LocalIoCoordinator coord=new LocalIoCoordinator(executor);
       var lease=coord.acquire();ok(lease!=null);
       CountDownLatch start=new CountDownLatch(1),finish=new CountDownLatch(1);
       var observed=lease.submit(()->{start.countDown();finish.await();return "real";});
       ok(start.await(2,TimeUnit.SECONDS));
       AtomicReference<String> notified=new AtomicReference<>();
       CountDownLatch ack=new CountDownLatch(1);
       observed.onComplete((v,e)->{notified.set(v);ack.countDown();});
       var cancelledCopy=observed.independentCopy();
       ok(cancelledCopy.cancel(true));
       var forgedCopy=observed.independentCopy();ok(forgedCopy.complete("fake"));
       ok(!observed.isDone()&&notified.get()==null);
       ok(coord.acquire()==null);
       try{observed.await(5,TimeUnit.MILLISECONDS);throw new AssertionError();}
       catch(TimeoutException expected){n++;}
       lease.abandonUnsubmitted();ok(coord.acquire()==null);
       finish.countDown();ok(observed.await(2,TimeUnit.SECONDS).equals("real"));
       ok(ack.await(2,TimeUnit.SECONDS)&&"real".equals(notified.get()));
       var after=coord.acquire();ok(after!=null); // completion proof after real release
       var failure=after.submit(()->{throw new IllegalArgumentException("synthetic private-text");});
       try{failure.await(2,TimeUnit.SECONDS);throw new AssertionError();}
       catch(ExecutionException expected){ok(expected.getCause().getMessage().equals("WORKER_FAILED"));}
       var afterFailure=coord.acquire();ok(afterFailure!=null);afterFailure.abandonUnsubmitted();
       var rejectedCoord=new LocalIoCoordinator(r->{throw new RejectedExecutionException("synthetic");});
       var rejected=rejectedCoord.acquire().submit(()->"never");
       try{rejected.await(2,TimeUnit.SECONDS);throw new AssertionError();}
       catch(ExecutionException e){ok("WORKER_REJECTED".equals(e.getCause().getMessage()));}
       var recovery=rejectedCoord.acquire();ok(recovery!=null);recovery.abandonUnsubmitted();
       var setup=coord.acquire();ok(setup!=null);
       try{setup.submit(null);throw new AssertionError();}catch(NullPointerException expected){setup.abandonUnsubmitted();}
       var recovered=coord.acquire();ok(recovered!=null);recovered.abandonUnsubmitted();
       System.out.println(n+" observation ownership/real acknowledgement/rejection checks passed");
    }finally{executor.shutdownNow();}
 }
}
