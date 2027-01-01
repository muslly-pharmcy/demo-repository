package com.musaly.secretary;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.widget.Toast;
import java.util.List;
import java.util.function.Consumer;

/** On-device only. No implicit fallback to a network recognition service. */
final class Dictation implements RecognitionListener {
    private final Activity host;
    private SpeechRecognizer engine;
    private AlertDialog prompt;
    private Consumer<String> target;
    private static final String UNAVAILABLE = "تعذّر التعرّف المحلي بالعربية. تحقق من حزمة اللغة أو استخدم الكتابة.";

    Dictation(Activity activity) { host=activity; }

    void start(Consumer<String> destination) {
        if (target!=null) return;
        target=destination;
        try {
            if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(host)) { fail(UNAVAILABLE); return; }
            if (host.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED) {
                host.requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},42);
                return;
            }
            listen();
        } catch (RuntimeException e) { fail(UNAVAILABLE); }
    }

    void permission(boolean granted) {
        if (target==null) return;
        if (!granted) { fail("لم تُمنح صلاحية الميكروفون. يمكنك الكتابة."); return; }
        listen();
    }

    private void listen() {
        try {
            engine=SpeechRecognizer.createOnDeviceSpeechRecognizer(host);
            prompt=new AlertDialog.Builder(host).setTitle("الإملاء بالعربية")
                .setMessage("تجهيز الميكروفون…").setNegativeButton("إلغاء",(d,i)->cancel())
                .setOnCancelListener(d->cancel()).show();
            engine.setRecognitionListener(this);
            engine.startListening(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE,"ar-SA"));
        } catch (RuntimeException e) { fail(UNAVAILABLE); }
    }

    void pause() { if (engine!=null) cancel(); }
    void cancel() {
        target=null;
        if (prompt!=null) { prompt.dismiss(); prompt=null; }
        SpeechRecognizer old=engine;
        engine=null;
        if (old!=null) {
            try { old.cancel(); } catch (RuntimeException ignored) {}
            try { old.destroy(); } catch (RuntimeException ignored) {}
        }
    }
    private void fail(String text) { cancel(); Toast.makeText(host,text,Toast.LENGTH_LONG).show(); }
    public void onReadyForSpeech(Bundle b) { if (prompt!=null) prompt.setMessage("أستمع الآن…"); }
    public void onEndOfSpeech() { if (prompt!=null) prompt.setMessage("جارٍ تحويل الكلام إلى نص…"); }
    public void onResults(Bundle b) {
        Consumer<String> sink=target;
        if (sink==null || engine==null) return;
        List<String> words=b==null ? null : b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (words==null || words.isEmpty() || words.get(0)==null || words.get(0).trim().isEmpty()) {
            fail("لم يصل كلام واضح."); return;
        }
        cancel();
        sink.accept(words.get(0));
    }
    public void onError(int code) { if (engine!=null) fail(UNAVAILABLE+" ("+code+")"); }
    public void onBeginningOfSpeech() {}
    public void onRmsChanged(float rms) {}
    public void onBufferReceived(byte[] bytes) {}
    public void onPartialResults(Bundle b) {}
    public void onEvent(int type,Bundle b) {}
}
