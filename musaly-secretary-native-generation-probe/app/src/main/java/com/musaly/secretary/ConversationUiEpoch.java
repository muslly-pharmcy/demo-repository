package com.musaly.secretary;

import java.util.concurrent.Executor;
import java.util.function.Consumer;

/** Source-only UI controller contract. UI must call send/clear/cancel/close on
 * main thread and supply callback executor that dispatches on main thread. */
final class ConversationUiEpoch {
    private final ConversationSession session;
    private final Executor worker,main;
    private long epoch;
    private boolean closed;
    ConversationUiEpoch(ConversationSession session,Executor worker,Executor main){this.session=session;this.worker=worker;this.main=main;}
    void send(String text,Consumer<ConversationSession.Turn> callback){
        final long token;
        final ConversationSession.Turn started;
        synchronized(this){
            if(closed)return;
            started=session.begin(text);
            if(started.status!=ConversationSession.Status.STARTED){callback.accept(started);return;}
            token=++epoch;
        }
        try{
            worker.execute(()->{
                ConversationSession.Turn finished=session.run(started);
                main.execute(()->{
                    synchronized(this){
                        if(!closed && epoch==token && (finished.status!=ConversationSession.Status.DRAFT || session.isCurrentDraft(finished)))
                            callback.accept(finished);
                    }
                });
            });
        }catch(RuntimeException e){cancel();}
    }
    synchronized void cancel(){epoch++;session.cancel();}
    synchronized void clear(){epoch++;session.clear();}
    synchronized void close(){closed=true;epoch++;session.clear();}
}
