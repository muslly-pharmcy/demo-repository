package com.musaly.nativechat;

import android.app.ActivityManager;
import android.content.Context;
import android.net.Uri;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.os.StatFs;
import android.provider.DocumentsContract;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.LongConsumer;

/** One app-private model. All file and inference operations run off the UI thread. */
public final class OfflineEngine {
    static final ModelImportCore.Pin LIGHT = new ModelImportCore.Pin("qwen3-06b-q8",639446688L,
        "9465e63a22add5354d9bb4b99e90117043c7124007664907259bd16d043bb031");
    // Existing baseline pin remains available to old focused tests.
    static final ModelImportCore.Pin PIN = LIGHT;
    private static final AtomicLong SEQUENCE = new AtomicLong();
    private static final Object LOCK = new Object();
    private final Context app;
    private volatile boolean ready;
    private volatile int profile;

    public OfflineEngine(Context context) {
        app = context.getApplicationContext();
        int saved=app.getSharedPreferences("local-model-profile",Context.MODE_PRIVATE).getInt("selected",0);
        profile=saved==1?1:0;
    }
    public boolean ready() { return ready; }
    public int profile() { return profile; }
    record Profile(ModelImportCore.Pin pin,String version,String source,String license,String template,String file){}
    static final Profile[] CATALOG={
        new Profile(LIGHT,"3-0.6B-Q8_0","https://huggingface.co/Qwen/Qwen3-0.6B-GGUF","Apache-2.0","Qwen3 final","Qwen3-0.6B-Q8_0.gguf"),
        new Profile(ModelImportCore.FOUR,"3-4B-Q4_K_M","https://huggingface.co/Qwen/Qwen3-4B-GGUF/tree/a9a60d009fa7ff9606305047c2bf77ac25dbec49","Apache-2.0","Qwen3 final","Qwen3-4B-Q4_K_M.gguf")
    };
    private ModelImportCore.Pin pin() { return CATALOG[profile].pin(); }
    public String modelLabel(){return profile==1?"Qwen3-4B Q4_K_M • تجريبي، 2.5 GB":"Qwen3-0.6B Q8_0 • محدود، 639 MB";}
    public String modelFilename(){return CATALOG[profile].file();}
    public void selectProfile(int index){
        if(index!=0&&index!=1)throw new IllegalArgumentException();
        synchronized(LOCK){if(profile==index)return;ready=false;profile=index;
            app.getSharedPreferences("local-model-profile",Context.MODE_PRIVATE).edit().putInt("selected",profile).apply();}
    }

    private Path folder() throws IOException {
        Path dir = app.getFilesDir().toPath().toRealPath().resolve("verified-local-models");
        Files.createDirectories(dir);
        if (Files.isSymbolicLink(dir) || !dir.equals(dir.toRealPath())) throw new IOException();
        return dir;
    }
    private boolean hot(){
        return app.getSystemService(android.os.PowerManager.class).getCurrentThermalStatus()
            >=android.os.PowerManager.THERMAL_STATUS_SEVERE;
    }
    public String resources(){
        ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo();
        app.getSystemService(ActivityManager.class).getMemoryInfo(m);
        return "RAM متاح "+(m.availMem>>20)+" MiB • تخزين "+(app.getFilesDir().getUsableSpace()>>20)
            +" MiB • CPU "+Runtime.getRuntime().availableProcessors()+" • مستوى الحرارة "
            +app.getSystemService(android.os.PowerManager.class).getCurrentThermalStatus();
    }
    private boolean enoughMemory() {
        ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo();
        app.getSystemService(ActivityManager.class).getMemoryInfo(m);
        long reserve=profile==1?(1536L << 20):(640L << 20);
        return !hot() && !m.lowMemory && m.availMem >= pin().bytes + Math.max(m.threshold,reserve);
    }
    private boolean verified(Path dir, BooleanSupplier stop) {
        return VerifiedModelFile.verify(dir,pin(),stop)==VerifiedModelFile.Status.VERIFIED;
    }
    public String prepare(Uri file, CancellationSignal stop, LongConsumer progress) throws IOException {
        synchronized (LOCK) {
            ready=false;
            Path dir=folder();
            if (file!=null && !verified(dir,stop::isCanceled)) {
                String authority=file.getAuthority();
                if (!"content".equals(file.getScheme()) ||
                    !("com.android.externalstorage.documents".equals(authority) ||
                      "com.android.providers.downloads.documents".equals(authority) ||
                      "com.android.providers.media.documents".equals(authority)) ||
                    !DocumentsContract.isDocumentUri(app,file))
                    return "اختر الملف من وحدة التخزين الداخلية في تطبيق الملفات.";
                ParcelFileDescriptor fd=app.getContentResolver().openFileDescriptor(file,"r",stop);
                if (fd==null) throw new IOException();
                ModelImportCore.Status result=ModelImportCore.importModel(
                    new ParcelFileDescriptor.AutoCloseInputStream(fd),dir,pin(),
                    ()->new StatFs(dir.toString()).getAvailableBytes(),stop::isCanceled,
                    bytes->progress.accept(bytes*100/pin().bytes),ModelImportCore.RESERVE);
                switch (result) {
                    case VERIFIED: break;
                    case NO_SPACE: return profile==1?"يلزم نحو 3.1 GB مساحة حرة إضافية لنسخ النموذج التجريبي.":"حرّر ١٫٢ غيغابايت على الأقل ثم أعد المحاولة.";
                    case CANCELLED: return "أُلغي الاستيراد.";
                    case INVALID: return "الملف مختلف أو ناقص. اختر "+modelFilename()+" الأصلي.";
                    default: return "تعذرت قراءة الملف أو تخزينه. حاول من التخزين الداخلي.";
                }
            } else if (file==null && !verified(dir,stop::isCanceled)) {
                return "اختر ملف النموذج من الهاتف للبدء.";
            }
            stop.throwIfCanceled();
            if (hot()) return "الملف محفوظ. انتظر حتى يبرد الجهاز ثم أعد الفحص.";
            if (!enoughMemory()) return "الملف محفوظ. أغلق التطبيقات الأخرى ثم اضغط على فحص النموذج.";
            LocalNative.init();
            ready=true;
            return "تم التحقق من الملف. سيُحمّل عند إرسال سؤالك.";
        }
    }

    public static long ticket() { return SEQUENCE.incrementAndGet(); }
    public static void cancel(long id) { if (id>0 && LocalNative.loaded()) LocalNative.cancel(id); }
    public String answer(byte[][] roles, byte[][] messages, long ticket, BooleanSupplier stop)
            throws IOException {
        synchronized (LOCK) {
            if (!ready || stop.getAsBoolean()) return null;
            Path dir=folder();
            if (!verified(dir,stop)) {
                if (!stop.getAsBoolean()) ready=false;
                return null;
            }
            if (stop.getAsBoolean()) return null;
            if (!enoughMemory()) { ready=false; return null; }
            byte[] raw=LocalNative.generate(dir.resolve(pin().filename()).toString()
                .getBytes(StandardCharsets.UTF_8),roles,messages,ticket);
            if (raw==null) return null;
            try {
                if (stop.getAsBoolean() || raw.length>16384) return null;
                return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(raw)).toString();
            } finally { Arrays.fill(raw,(byte)0); }
        }
    }
}

