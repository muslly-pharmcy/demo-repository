package com.musaly.secretary;

import com.musaly.nativechat.AndroidLocalProvider;
import java.util.*;
import java.util.concurrent.*;

/** Proposed package bridge to exact ConversationSession.LocalModel interface.
 *  No auto init, no path, no persistence, no tool invocation. */
final class ConversationNativeAdapter implements ConversationSession.LocalModel {
    private final AndroidLocalProvider provider;
    private final AndroidLocalProvider.Model selected;
    ConversationNativeAdapter(AndroidLocalProvider provider, AndroidLocalProvider.Model explicitlySelected) {
        this.provider=Objects.requireNonNull(provider);
        this.selected=explicitlySelected;
    }
    @Override public ConversationSession.ModelState state() {
        // The model must be release-qualified first. Current provider gate false.
        // A later version must add an explicit preparation receipt before READY.
        return ConversationSession.ModelState.UNAVAILABLE;
    }
    @Override public ConversationSession.Result generateFinal(List<ConversationSession.Message> prompt,
                                                               ConversationSession.Cancellation cancellation) {
        if(cancellation.isRequested())return result(ConversationSession.Completion.CANCELLED,null);
        // Keep gate here as defense in depth. Native system prompt is fixed;
        // ConversationSession.SYSTEM differs and cannot be silently dropped in release.
        if(state()!=ConversationSession.ModelState.READY || !AndroidLocalProvider.qualified(selected))
            return result(ConversationSession.Completion.FAILED,null);
        if(prompt==null||prompt.size()<2||prompt.get(0).role!=ConversationSession.Role.SYSTEM)
            return result(ConversationSession.Completion.FAILED,null);
        ArrayList<String> roles=new ArrayList<>(),messages=new ArrayList<>();
        for(int i=1;i<prompt.size();i++){
            ConversationSession.Message m=prompt.get(i);
            if(m.role==ConversationSession.Role.SYSTEM)return result(ConversationSession.Completion.FAILED,null);
            roles.add(m.role==ConversationSession.Role.USER?"user":"assistant");messages.add(m.text);
        }
        AndroidLocalProvider.Generation job=provider.beginGeneration(selected,roles,messages);
        long until=System.nanoTime()+TimeUnit.MINUTES.toNanos(5);
        boolean requestedStop=false,timedOut=false;
        try{
            while(true){
                if(!requestedStop && (cancellation.isRequested()||System.nanoTime()-until>=0)){
                    timedOut=!cancellation.isRequested();
                    requestedStop=true;job.cancel();
                    // Hold this session's worker slot until provider acknowledges
                    // actual completion. No fake timeout release.
                }
                try{
                    AndroidLocalProvider.Result r=job.completion().await(100,TimeUnit.MILLISECONDS);
                    if(cancellation.isRequested())return result(ConversationSession.Completion.CANCELLED,null);
                    if(requestedStop)return result(timedOut?ConversationSession.Completion.INCOMPLETE:ConversationSession.Completion.CANCELLED,null);
                    if(r.status==AndroidLocalProvider.Status.FINAL&&r.finalText!=null)
                        return result(ConversationSession.Completion.FINAL,r.finalText);
                    if(r.status==AndroidLocalProvider.Status.CANCELLED)return result(ConversationSession.Completion.CANCELLED,null);
                    return result(ConversationSession.Completion.FAILED,null);
                }catch(TimeoutException ignored){}
            }
        }catch(InterruptedException e){job.cancel();Thread.currentThread().interrupt();return result(ConversationSession.Completion.CANCELLED,null);}
         catch(ExecutionException e){job.cancel();return result(ConversationSession.Completion.FAILED,null);}
    }
    private static ConversationSession.Result result(ConversationSession.Completion c,String s){return new ConversationSession.Result(c,s);}
}
