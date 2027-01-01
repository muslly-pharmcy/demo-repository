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

final class PhoneModel implements ConversationSession.LocalModel {
    private final OfflineEngine engine;
    private final boolean debug;
    private volatile boolean preparing;
    private volatile long ticket;
    PhoneModel(Context context) { engine=new OfflineEngine(context);debug=(context.getApplicationInfo().flags&android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE)!=0; }

    @Override public ConversationSession.ModelState state() {
        if (preparing) return ConversationSession.ModelState.LOADING;
        return engine.ready()?ConversationSession.ModelState.READY:ConversationSession.ModelState.NOT_LOADED;
    }
    void stop() { OfflineEngine.cancel(ticket); }
    int profile(){return engine.profile();}
    String modelLabel(){return engine.modelLabel();}
    String modelFilename(){return engine.modelFilename();}
    void selectProfile(int index){engine.selectProfile(index);}
    void startCheck() { preparing=true; }
    String prepare(Uri uri, CancellationSignal cancel, LongConsumer progress) {
        try { return engine.prepare(uri,cancel,progress); }
        catch (Exception | LinkageError | OutOfMemoryError error) {
            return cancel.isCanceled()?"أُلغي الفحص.":"تعذّر تجهيز المحرك. تحقق من الملف والمساحة والذاكرة.";
        } finally { preparing=false; }
    }

    private static String failureCode(Throwable error){
        if(error instanceof OutOfMemoryError)return "JAVA_MEMORY";
        if(error instanceof IOException)return "LOCAL_IO";
        if(error instanceof LinkageError)return "NATIVE_LINK";
        String code=error.getMessage();
        if(code==null)return "UNKNOWN_LOCAL_FAILURE";
        switch(code){
            case "BUSY":case "STALE_TICKET":case "CANCELLED_OR_TIMEOUT":case "INVALID_HISTORY":
            case "USER_CANCELLED":case "DEADLINE_SETUP":case "DEADLINE_MODEL_LOAD":case "DEADLINE_CONTEXT":
            case "DEADLINE_PREFILL":case "DEADLINE_GENERATION":
            case "INVALID_INPUT":case "SYSTEM_REQUIRED":case "INVALID_SYSTEM":case "UNSUPPORTED_MODEL_PIN":
            case "MODEL_LOAD_FAILED":case "UNSUPPORTED_MODEL":case "TEMPLATE_REQUIRED":case "TEMPLATE_UNSUPPORTED":
            case "TOKENIZER_UNAVAILABLE":case "CONTEXT_LIMIT":case "CONTEXT_CREATE_FAILED":case "SAMPLER_CREATE_FAILED":
            case "DECODE_FAILED":case "UNEXPECTED_CONTROL_TOKEN":case "OUTPUT_LIMIT":case "NON_FINAL_OUTPUT":
            case "EMPTY_OR_TRUNCATED_OUTPUT":case "NATIVE_MEMORY_EXHAUSTED":case "NATIVE_FAILURE":
            case "MODEL_NOT_READY":case "MODEL_REVERIFY_FAILED":case "MEMORY_ADMISSION_FAILED":case "NATIVE_NO_RESULT":
                return code;
            default:return "UNKNOWN_LOCAL_FAILURE";
        }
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
        } catch (IOException | RuntimeException | LinkageError | OutOfMemoryError error) {
            // Debug QA only: fixed categories, no exception text, path, prompts, output or data.
            if(debug && !cancel.isRequested()) android.util.Log.i("MusalyLocalQA",failureCode(error));
        } finally { ticket=0; }
        ConversationSession.Completion result=cancel.isRequested()?ConversationSession.Completion.CANCELLED:
            reply==null?ConversationSession.Completion.FAILED:ConversationSession.Completion.FINAL;
        return new ConversationSession.Result(result,reply);
    }
}
