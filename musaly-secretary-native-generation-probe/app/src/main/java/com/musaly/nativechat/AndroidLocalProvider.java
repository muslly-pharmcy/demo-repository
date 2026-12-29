package com.musaly.nativechat;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Build;
import java.nio.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Isolated proposed provider; not wired to app or UI. No network, no auto load,
 * no arbitrary paths. Both model quality gates remain closed. */
public final class AndroidLocalProvider {
    public enum Model { QWEN3_4B, QWEN3_8B }
    public enum Status { FINAL, NOT_QUALIFIED, BUSY, CANCELLED, MODEL_INVALID, DEVICE_UNSUPPORTED, LOW_MEMORY, INVALID_INPUT, FAILED }
    public static final class Result {
        public final Status status;
        public final String finalText;
        private Result(Status s,String text){status=s;finalText=text;}
    }
    // Deliberately not runtime configurable: new release qualification needed.
    private static final boolean ENABLE_LOCAL_GENERATION=false;
    private static final boolean FOUR_QUALITY_QUALIFIED=false, EIGHT_QUALITY_QUALIFIED=false;
    private static final long GIB=1024L*1024*1024;
    // Shared exclusive ownership with verified SAF import.
    private static final AtomicLong NEXT=new AtomicLong();
    private static final AtomicReference<Request> ACTIVE=new AtomicReference<>();
    private final Context context;
    public AndroidLocalProvider(Context context){this.context=context.getApplicationContext();}
    private static final class Request {
        final long ticket=NEXT.incrementAndGet();
        final AtomicBoolean cancelled=new AtomicBoolean();
    }
    private static Result status(Status s){return new Result(s,null);}
    private static ModelImportCore.Pin pin(Model m){
        switch(m){case QWEN3_4B:return ModelImportCore.FOUR;case QWEN3_8B:return ModelImportCore.EIGHT;default:throw new IllegalArgumentException();}
    }
    public static boolean qualified(Model m){
        // Native generation bridge only accepts 3.5–5B params currently:
        // 8B needs explicit native policy revision, then recompilation/test.
        return ENABLE_LOCAL_GENERATION && m==Model.QWEN3_4B && FOUR_QUALITY_QUALIFIED;
    }
    private Status preflight(Model model){
        if(Build.VERSION.SDK_INT<33)return Status.DEVICE_UNSUPPORTED;
        boolean abi=false;for(String a:Build.SUPPORTED_ABIS)if("arm64-v8a".equals(a)||"x86_64".equals(a))abi=true;
        if(!abi)return Status.DEVICE_UNSUPPORTED;
        ActivityManager am=(ActivityManager)context.getSystemService(Context.ACTIVITY_SERVICE);
        if(am==null)return Status.DEVICE_UNSUPPORTED;
        ActivityManager.MemoryInfo info=new ActivityManager.MemoryInfo();am.getMemoryInfo(info);
        long need=pin(model).bytes+Math.max(info.threshold,(model==Model.QWEN3_4B?2:3)*GIB);
        return !info.lowMemory&&info.availMem>=need&&info.totalMem>=need?null:Status.LOW_MEMORY;
    }
    private static byte[][] encode(List<String> values){
        byte[][] bytes=new byte[values.size()][];
        for(int i=0;i<values.size();i++)bytes[i]=values.get(i).getBytes(StandardCharsets.UTF_8);
        return bytes;
    }
    private static boolean historyValid(List<String> roles,List<String> messages){
        if(roles==null||messages==null||roles.size()!=messages.size()||roles.isEmpty()||roles.size()>9||roles.size()%2==0)return false;
        int total=0;
        for(int i=0;i<roles.size();i++){
            if(!(i%2==0?"user":"assistant").equals(roles.get(i))||messages.get(i)==null)return false;
            String s=messages.get(i);int len=s.getBytes(StandardCharsets.UTF_8).length;total+=len;
            if(len==0||len>2048||total>8192||s.indexOf('\0')>=0||s.contains("<|")||s.contains("<think>")||s.contains("</think>")||s.contains("/think"))return false;
        }
        return true;
    }
    /** Caller is explicit model selection at a qualified release, not autonomous.
     * Never accepts a path, imports files, or stores history/output. */
    public static final class Generation {
        private final Request request;
        private final CompletionObservation<Result> completion;
        private Generation(Request request,CompletionObservation<Result> completion){this.request=request;this.completion=completion;}
        public CompletionObservation<Result> completion(){return completion;}
        /** Only cancel this exact ticket; never cancel a later request. */
        public void cancel(){
            if(request!=null && ACTIVE.get()==request){
                request.cancelled.set(true);
                if(LocalNative.loaded()) LocalNative.cancel(request.ticket);
            }
        }
    }
    private static Generation immediate(Status state){return new Generation(null,CompletionObservation.completed(status(state)));}
    public Generation beginGeneration(Model selected,List<String> roles,List<String> messages){
        if(selected==null||!qualified(selected))return immediate(Status.NOT_QUALIFIED);
        if(!historyValid(roles,messages))return immediate(Status.INVALID_INPUT);
        List<String> r=List.copyOf(roles),m=List.copyOf(messages);
        Request req=new Request();
        LocalIoCoordinator.Lease lease=LocalIoCoordinator.tryAcquire();
        if(lease==null)return immediate(Status.BUSY);
        if(!ACTIVE.compareAndSet(null,req)){lease.abandonUnsubmitted();return immediate(Status.BUSY);}
        try {
            CompletionObservation<Result> obs=lease.submit(()->{
                Result result=status(Status.FAILED);
                try{
                    result=perform(req,selected,r,m);
                }catch(OutOfMemoryError e){result=status(Status.LOW_MEMORY);}
                 catch(LinkageError|Exception e){result=status(Status.FAILED);}
                finally{ACTIVE.compareAndSet(req,null);}
                if(req.cancelled.get())result=status(Status.CANCELLED);
                return result;
            });
            // Also clear the slot on submit rejection; observer cannot spoof this.
            obs.onComplete((v,e)->ACTIVE.compareAndSet(req,null));
            return new Generation(req,obs);
        }catch(RuntimeException submitFailure){
            ACTIVE.compareAndSet(req,null);lease.abandonUnsubmitted();return immediate(Status.FAILED);
        }
    }
    private Result perform(Request req,Model selected,List<String> roles,List<String> messages)throws Exception{
        if(req.cancelled.get())return status(Status.CANCELLED);
        Status p=preflight(selected);if(p!=null)return status(p);
        Path root=context.getFilesDir().toPath().toRealPath();
        Path dir=root.resolve("verified-local-models");
        ModelImportCore.Pin pin=pin(selected);
        VerifiedModelFile.Status v=VerifiedModelFile.verify(dir,pin,req.cancelled::get);
        if(v==VerifiedModelFile.Status.CANCELLED)return status(Status.CANCELLED);
        if(v!=VerifiedModelFile.Status.VERIFIED)return status(Status.MODEL_INVALID);
        p=preflight(selected);if(p!=null)return status(p);
        if(req.cancelled.get())return status(Status.CANCELLED);
        // Only here, after current integrity/ABI/memory checks and immutable release gate.
        LocalNative.init();
        if(req.cancelled.get())return status(Status.CANCELLED);
        byte[] raw=LocalNative.generate(dir.resolve(pin.filename()).toString().getBytes(StandardCharsets.UTF_8),
                encode(roles),encode(messages),req.ticket);
        if(raw==null)return status(req.cancelled.get()?Status.CANCELLED:Status.FAILED);
        try {
            if(req.cancelled.get())return status(Status.CANCELLED);
            if(raw.length==0||raw.length>8192)return status(Status.FAILED);
            String finalText=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(raw)).toString();
            if(finalText.isBlank()||finalText.indexOf('\0')>=0||finalText.contains("<|")||finalText.contains("<think>")||finalText.contains("</think>"))
                return status(Status.FAILED);
            return new Result(Status.FINAL,finalText);
        }finally{Arrays.fill(raw,(byte)0);}
    }
}
