package com.musaly.secretary;

import android.content.Context;
import android.net.Uri;
import android.os.CancellationSignal;
import com.musaly.nativechat.OfflineEngine;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.function.LongConsumer;

final class PhoneModel implements ModelProvider {
    private final OfflineEngine engine;
    private volatile boolean preparing;
    private volatile long ticket;
    PhoneModel(Context context) { engine=new OfflineEngine(context); }

    @Override public ConversationSession.ModelState state() {
        if (preparing) return ConversationSession.ModelState.LOADING;
        return engine.ready()?ConversationSession.ModelState.READY:ConversationSession.ModelState.NOT_LOADED;
    }
    public void stop() { OfflineEngine.cancel(ticket); }
    String resources(){return engine.resources();}
    int profile(){return engine.profile();}
    public String modelLabel(){return engine.modelLabel();}
    String modelFilename(){return engine.modelFilename();}
    void selectProfile(int index){engine.selectProfile(index);}
    void startCheck() { preparing=true; }
    String prepare(Uri uri, CancellationSignal cancel, LongConsumer progress) {
        try { return engine.prepare(uri,cancel,progress); }
        catch (Exception | LinkageError | OutOfMemoryError error) {
            return cancel.isCanceled()?"أُلغي الفحص.":"تعذّر تجهيز المحرك. تحقق من الملف والمساحة والذاكرة.";
        } finally { preparing=false; }
    }

    @Override public ConversationSession.Result generateFinal(List<ConversationSession.Message> prompt,
                                                              ConversationSession.Cancellation cancel) {
        String reply=null;
        try {
            byte[][] roles=new byte[prompt.size()][], messages=new byte[prompt.size()][];
            for (int i=0;i<prompt.size();i++) {
                ConversationSession.Message m=prompt.get(i);
                roles[i]=m.role.name().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
                messages[i]=m.text.getBytes(StandardCharsets.UTF_8);
            }
            ticket=OfflineEngine.ticket();
            if (!cancel.isRequested()) reply=engine.answer(roles,messages,ticket,cancel::isRequested);
        } catch (IOException | RuntimeException | LinkageError | OutOfMemoryError ignored) {
            // Never display native exceptions or partially generated text.
        } finally { ticket=0; }
        ConversationSession.Completion result=cancel.isRequested()?ConversationSession.Completion.CANCELLED:
            reply==null?ConversationSession.Completion.FAILED:ConversationSession.Completion.FINAL;
        return new ConversationSession.Result(result,reply);
    }
}

