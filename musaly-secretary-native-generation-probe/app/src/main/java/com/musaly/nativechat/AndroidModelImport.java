package com.musaly.nativechat;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.StatFs;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.database.Cursor;
import java.io.*;
import java.nio.file.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.CompletableFuture;
import java.util.function.LongConsumer;

/** Staged adapter: intentionally disabled. Caller must explicitly display candidate
 * identity/size/requirements, get consent, start picker, handle its exact result,
 * and run importer on serial worker. Never access broad storage or network. */
final class AndroidModelImport {
    static final boolean IMPORT_EXPERIMENT_ENABLED=false;
    static final boolean FOUR_RUNTIME_QUALIFIED=false;
    static final boolean EIGHT_RUNTIME_QUALIFIED=false;
    enum Model { FOUR, EIGHT }
    static ModelImportCore.Pin pin(Model model) {
        switch(model){case FOUR:return ModelImportCore.FOUR;case EIGHT:return ModelImportCore.EIGHT;default:throw new IllegalArgumentException();}
    }
    static final long GIB=1024L*1024*1024;
    static long ramReserve(Model model){return model==Model.FOUR?2*GIB:3*GIB;}
    static String consentText(Model model) {
        ModelImportCore.Pin p=pin(model);
        return "استيراد "+p.id+" بحجم "+p.bytes+" بايت من ملف تختاره بنفسك. سيتم فحص بصمة الملف وحفظ نسخة خاصة دون اتصال من التطبيق. النموذج غير معتمد للتشغيل بعد.";
    }
    static boolean memoryAndAbi(Context c,Model m){
        if(Build.VERSION.SDK_INT<33)return false;
        boolean supported=false;
        for(String abi:Build.SUPPORTED_ABIS) if(abi.equals("arm64-v8a")||abi.equals("x86_64")) supported=true;
        if(!supported)return false;
        ActivityManager manager=(ActivityManager)c.getSystemService(Context.ACTIVITY_SERVICE);
        if(manager==null)return false;
        ActivityManager.MemoryInfo info=new ActivityManager.MemoryInfo();manager.getMemoryInfo(info);
        long need=Math.addExact(pin(m).bytes,Math.max(ramReserve(m),info.threshold));
        return !info.lowMemory&&info.totalMem>=need&&info.availMem>=need;
    }
    static Intent picker(){
        if(!IMPORT_EXPERIMENT_ENABLED)throw new IllegalStateException("IMPORT_NOT_QUALIFIED");
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/octet-stream");
        i.putExtra(Intent.EXTRA_LOCAL_ONLY,true);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        return i;
    }
    /** Caller passes only this activity's one-time result after positive consent.
     * External storage document provider only avoids selecting cloud providers.
     * Folder path must be private; neither URI nor document name is logged. */
    static final class ImportJob{
        final AtomicBoolean cancelled=new AtomicBoolean();
        final CancellationSignal signal=new CancellationSignal();
        private CompletionObservation<ModelImportCore.Status> completion;
        CompletionObservation<ModelImportCore.Status> completion(){return completion;}
        void cancel(){cancelled.set(true);signal.cancel();} // provider may ignore; no early release
    }
    static ImportJob importSelectedAsync(Context c,Model model,Uri selected,boolean consented,LongConsumer progress){
        ImportJob job=new ImportJob();
        if(!IMPORT_EXPERIMENT_ENABLED||!consented){job.completion=CompletionObservation.completed(ModelImportCore.Status.INVALID);return job;}
        LocalIoCoordinator.Lease lease=LocalIoCoordinator.tryAcquire();
        if(lease==null){job.completion=CompletionObservation.completed(ModelImportCore.Status.BUSY);return job;}
        try{
            job.completion=lease.submit(()->importSelected(c.getApplicationContext(),model,selected,consented,job,progress));
        }catch(RuntimeException e){lease.abandonUnsubmitted();job.completion=CompletionObservation.completed(ModelImportCore.Status.IO_ERROR);}
        return job;
    }
    private static ModelImportCore.Status importSelected(Context c,Model model,Uri selected,boolean consented,
                                                  ImportJob job,LongConsumer progress) {
        if(!IMPORT_EXPERIMENT_ENABLED||!consented||selected==null||!memoryAndAbi(c,model)||
           !"content".equals(selected.getScheme())||
           !"com.android.externalstorage.documents".equals(selected.getAuthority())||
           !DocumentsContract.isDocumentUri(c,selected)) return ModelImportCore.Status.INVALID;
        ModelImportCore.Pin p=pin(model);
        if(job.cancelled.get())return ModelImportCore.Status.CANCELLED;
        try {
            // SAF provider may omit size: reject because this stage requires exact known size.
            try(Cursor cursor=c.getContentResolver().query(selected,new String[]{OpenableColumns.SIZE},null,null,null,job.signal)){
                if(cursor==null||!cursor.moveToFirst()||cursor.isNull(0)||cursor.getLong(0)!=p.bytes)return ModelImportCore.Status.INVALID;
            }
            Path files=c.getFilesDir().toPath().toRealPath();
            Path dir=files.resolve("verified-local-models");
            Files.createDirectories(dir);
            if(!dir.toRealPath().equals(dir)||Files.isSymbolicLink(dir))return ModelImportCore.Status.INVALID;
            if(new StatFs(dir.toString()).getAvailableBytes()<Math.addExact(p.bytes,ModelImportCore.RESERVE))return ModelImportCore.Status.NO_SPACE;
            ParcelFileDescriptor fd=c.getContentResolver().openFileDescriptor(selected,"r",job.signal);
            if(fd==null)return ModelImportCore.Status.IO_ERROR;
            InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(fd);
            return ModelImportCore.importModel(in,dir,p,()->new StatFs(dir.toString()).getAvailableBytes(),
                    job.cancelled::get,progress,ModelImportCore.RESERVE);
        } catch(Exception e){return job.cancelled.get()?ModelImportCore.Status.CANCELLED:ModelImportCore.Status.IO_ERROR;}
    }
}
