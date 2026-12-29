package com.musaly.jais.runtimeqa;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.Instrumentation;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.security.*;
import java.util.concurrent.*;

/** Custom instrumentation only, invoked on a newly created CI x86_64 emulator.
 * No runtime permission, network, UI or external model path. */
public final class JaisSmokeInstrumentation extends Instrumentation {
    private static final long MODEL_BYTES=3156606176L, GIB=1024L*1024*1024;
    private static final String SHA="d2039e169049f0646f79bc27aec82ffc0842ff9af1bf75bfc16628929636e09a";
    private Bundle args;
    @Override public void onCreate(Bundle b){super.onCreate(b);args=b;start();}
    @Override public void onStart(){
        Bundle result=new Bundle();
        ExecutorService worker=Executors.newSingleThreadExecutor();
        java.util.concurrent.atomic.AtomicBoolean stop=new java.util.concurrent.atomic.AtomicBoolean();
        java.util.concurrent.atomic.AtomicBoolean loaded=new java.util.concurrent.atomic.AtomicBoolean();
        try{
            Context c=getTargetContext();
            // The test runner must explicitly supply the synthetic QA marker.
            if(args==null||!"jais-one-synthetic-conversation".equals(args.getString("scope"))||Build.VERSION.SDK_INT!=33
                    ||!java.util.Arrays.asList(Build.SUPPORTED_ABIS).contains("x86_64"))
                throw new IllegalStateException("UNSUPPORTED_TEST_ENV");
            ActivityManager am=(ActivityManager)c.getSystemService(Context.ACTIVITY_SERVICE);
            if(am==null)throw new IllegalStateException("MEMORY_UNKNOWN");
            ActivityManager.MemoryInfo info=new ActivityManager.MemoryInfo();am.getMemoryInfo(info);
            long need=MODEL_BYTES+Math.max(2*GIB,info.threshold);
            result.putLong("total_mem",info.totalMem);result.putLong("available_mem",info.availMem);
            if(info.lowMemory||info.totalMem<need||info.availMem<need)throw new IllegalStateException("RAM_HOLD");
            Path dir=c.getFilesDir().toPath().toRealPath();
            Path file=dir.resolve("qa-jais-verified.gguf");
            if(Files.isSymbolicLink(file)||!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)||Files.size(file)!=MODEL_BYTES)
                throw new IllegalStateException("MODEL_IDENTITY_HOLD");
            Future<String[]> future=worker.submit(()->{
                MessageDigest digest=MessageDigest.getInstance("SHA-256");
                long bytes=0;
                try(InputStream in=Files.newInputStream(file,LinkOption.NOFOLLOW_LINKS)){
                    byte[] b=new byte[65536];int n;
                    while((n=in.read(b))!=-1){if(stop.get()||Thread.currentThread().isInterrupted())throw new InterruptedException();bytes+=n;if(bytes>MODEL_BYTES)throw new IOException();digest.update(b,0,n);}
                }
                StringBuilder hash=new StringBuilder();for(byte x:digest.digest())hash.append(String.format(java.util.Locale.ROOT,"%02x",x&255));
                if(bytes!=MODEL_BYTES||!SHA.equals(hash.toString()))throw new IllegalStateException("MODEL_HASH_HOLD");
                ActivityManager.MemoryInfo current=new ActivityManager.MemoryInfo();am.getMemoryInfo(current);
                if(current.lowMemory||current.availMem<need)throw new IllegalStateException("RAM_HOLD");
                if(stop.get())throw new InterruptedException();
                JaisRuntimeNative.loadForVerifiedQa();loaded.set(true);
                if(stop.get()){JaisRuntimeNative.cancel();throw new InterruptedException();}
                byte[][] output=JaisRuntimeNative.runQa(file.toString().getBytes(StandardCharsets.UTF_8));
                if(output==null||output.length!=2)throw new IllegalStateException("NO_FINAL");
                String[] finals=new String[2];
                for(int i=0;i<2;i++){
                    if(output[i]==null||output[i].length==0||output[i].length>8192)throw new IllegalStateException("NO_FINAL");
                    finals[i]=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(output[i])).toString();
                    java.util.Arrays.fill(output[i],(byte)0);
                    if(finals[i].isBlank())throw new IllegalStateException("NO_FINAL");
                }
                return finals;
            });
            long start=android.os.SystemClock.elapsedRealtime();
            String[] finals;
            try{finals=future.get(300,TimeUnit.SECONDS);}
            catch(TimeoutException e){
                stop.set(true);try{if(loaded.get())JaisRuntimeNative.cancel();}catch(LinkageError ignored){}
                // Do NOT claim termination by cancelling a Future. Harness must
                // terminate isolated emulator if worker fails to acknowledge.
                result.putString("status","TIMEOUT_HOLD_NO_TERMINATION_PROOF");finish(Activity.RESULT_CANCELED,result);return;
            }
            result.putLong("elapsed_ms",android.os.SystemClock.elapsedRealtime()-start);
            result.putString("status","TWO_FINALS_OBSERVED_REVIEW_REQUIRED");
            result.putString("synthetic_turn_1",finals[0]);
            result.putString("synthetic_turn_2",finals[1]);
            finish(Activity.RESULT_OK,result);
        }catch(Exception|LinkageError|OutOfMemoryError e){
            // No exception data/path. One isolated test only.
            result.putString("status","QA_HOLD");
            finish(Activity.RESULT_CANCELED,result);
        }finally{worker.shutdown();} // actual worker completion is independent of instrumentation result on timeout
    }
}
