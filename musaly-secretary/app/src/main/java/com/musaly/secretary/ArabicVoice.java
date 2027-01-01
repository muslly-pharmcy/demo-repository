package com.musaly.secretary;

import android.app.Activity;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;

final class ArabicVoice {
    interface Listener { void state(boolean talking, String issue); }
    private TextToSpeech engine;
    private boolean ready, closed;
    private int sequence;
    private final Listener listener;
    private String issue = "يجري تجهيز الصوت، حاول بعد لحظات.";
    private static final String UNAVAILABLE = "تعذّر النطق بالعربية. تحقّق من تثبيت صوت عربي في إعدادات تحويل النص إلى كلام.";
    ArabicVoice(Activity host, Listener listener) {
        this.listener = listener;
        try {
            engine = new TextToSpeech(host.getApplicationContext(), result ->
                host.getWindow().getDecorView().post(() -> {
                    if (closed) return;
                    issue = UNAVAILABLE;
                    if (engine == null || result != TextToSpeech.SUCCESS) return;
                    try {
                        Voice selected=null;
                        for (Voice candidate : engine.getVoices()) {
                            if (!"ar".equals(candidate.getLocale().getLanguage()) || candidate.isNetworkConnectionRequired()
                                    || candidate.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) continue;
                            selected=candidate;
                            if ("SA".equals(candidate.getLocale().getCountry())) break;
                        }
                        if (selected==null || engine.setVoice(selected)!=TextToSpeech.SUCCESS) return;
                        engine.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                            private void update(String id, boolean active, String error) {
                                host.runOnUiThread(() -> {
                                    if (!closed && String.valueOf(sequence).equals(id)) listener.state(active,error);
                                });
                            }
                            public void onStart(String id) { update(id,true,null); }
                            public void onDone(String id) { update(id,false,null); }
                            public void onError(String id) { update(id,false,UNAVAILABLE); }
                        });
                        ready = true;
                    } catch (RuntimeException ignored) { ready = false; }
                }));
        } catch (RuntimeException unavailable) { issue = UNAVAILABLE; }
    }
    void speak(String message) {
        if (!ready || closed) { listener.state(false,issue); return; }
        try {
            int result = engine.speak(message,TextToSpeech.QUEUE_FLUSH,null,String.valueOf(++sequence));
            // The stop control must work while queued, not just after onStart.
            listener.state(result == TextToSpeech.SUCCESS,result == TextToSpeech.SUCCESS ? null : UNAVAILABLE);
        } catch (RuntimeException unavailable) {
            listener.state(false,UNAVAILABLE);
        }
    }
    void stop() {
        sequence++;
        if (ready && engine!=null) {
            try { engine.stop(); } catch (RuntimeException ignored) { /* service stopped */ }
        }
        listener.state(false,null);
    }
    void close() {
        closed = true;
        if (engine != null) {
            try { engine.shutdown(); } catch (RuntimeException ignored) { /* service closed */ }
        }
    }
}
