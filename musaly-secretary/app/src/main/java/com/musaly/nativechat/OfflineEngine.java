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
    static final ModelImportCore.Pin PIN = new ModelImportCore.Pin("qwen3-06b-q8",639446688L,
        "9465e63a22add5354d9bb4b99e90117043c7124007664907259bd16d043bb031");
    private static final AtomicLong SEQUENCE = new AtomicLong();
    private static final Object LOCK = new Object();
    private final Context app;
    private volatile boolean ready;

    public OfflineEngine(Context context) { app = context.getApplicationContext(); }
    public boolean ready() { return ready; }

    private Path folder() throws IOException {
        Path dir = app.getFilesDir().toPath().toRealPath().resolve("verified-local-models");
        Files.createDirectories(dir);
        if (Files.isSymbolicLink(dir) || !dir.equals(dir.toRealPath())) throw new IOException();
        return dir;
    }
    private boolean enoughMemory() {
        ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo();
        app.getSystemService(ActivityManager.class).getMemoryInfo(m);
        return !m.lowMemory && m.availMem >= PIN.bytes + Math.max(m.threshold, 640L << 20);
    }
    private boolean verified(Path dir, BooleanSupplier stop) {
        return VerifiedModelFile.verify(dir,PIN,stop)==VerifiedModelFile.Status.VERIFIED;
    }
    public String prepare(Uri file, CancellationSignal stop, LongConsumer progress) throws IOException {
        synchronized (LOCK) {
            ready=false;
            Path dir=folder();
            if (file!=null) {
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
                    new ParcelFileDescriptor.AutoCloseInputStream(fd),dir,PIN,
                    ()->new StatFs(dir.toString()).getAvailableBytes(),stop::isCanceled,
                    bytes->progress.accept(bytes*100/PIN.bytes),ModelImportCore.RESERVE);
                switch (result) {
                    case VERIFIED: break;
                    case NO_SPACE: return "حرّر ١٫٢ غيغابايت على الأقل ثم أعد المحاولة.";
                    case CANCELLED: return "أُلغي الاستيراد.";
                    case INVALID: return "الملف مختلف أو ناقص. اختر Qwen3-0.6B-Q8_0.gguf الأصلي.";
                    default: return "تعذرت قراءة الملف أو تخزينه. حاول من التخزين الداخلي.";
                }
            } else if (!verified(dir,stop::isCanceled)) {
                return "اختر ملف النموذج من الهاتف للبدء.";
            }
            stop.throwIfCanceled();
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
            byte[] raw=LocalNative.generate(dir.resolve(PIN.filename()).toString()
                .getBytes(StandardCharsets.UTF_8),roles,messages,ticket);
            if (raw==null) return null;
            try {
                if (stop.getAsBoolean() || raw.length>16384) return null;
                return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(raw)).toString();
            } finally { Arrays.fill(raw,(byte)0); }
        }
    }
}
