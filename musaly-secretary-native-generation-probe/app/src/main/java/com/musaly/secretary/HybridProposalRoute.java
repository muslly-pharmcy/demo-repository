package com.musaly.secretary;

import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import com.musaly.nativechat.CompletionObservation;

/** Separate typed draft path. Future native implementation must implement
 * fixed HYBRID_DRAFT mode, not general chat or supplied grammar.
 * No scheduling, saving, execution or generic JSON propagation. */
final class HybridProposalRoute {
    static final boolean RELEASE_QUALIFIED=false;
    enum Status { NOT_QUALIFIED, BUSY, CANCELLED, INVALID_FINAL, PROPOSAL, FAILED }
    static final class Result{
        final Status status;final HybridProposal proposal;
        private Result(Status s,HybridProposal p){status=s;proposal=p;}
    }
    interface Request{CompletionObservation<String> finalOnly();void cancel();}
    interface Extractor{boolean qualified();Request begin(String userText);}
    private final Extractor extractor;
    private final Executor main;
    private long epoch;
    private Request active;
    private boolean closed;
    HybridProposalRoute(Extractor extractor,Executor main){this.extractor=extractor;this.main=main;}
    synchronized void request(String input,Consumer<Result> cb){
        if(closed)return;
        if(!RELEASE_QUALIFIED||!extractor.qualified()){cb.accept(new Result(Status.NOT_QUALIFIED,null));return;}
        if(active!=null){cb.accept(new Result(Status.BUSY,null));return;}
        if(input==null||input.isBlank()||input.length()>1200){cb.accept(new Result(Status.FAILED,null));return;}
        long ticket=++epoch;
        try{
            Request req=extractor.begin(input);
            active=Objects.requireNonNull(req);
            req.finalOnly().onComplete((text,error)->main.execute(()->{
                synchronized(this){
                    if(active!=req)return;
                    // Even stale completion acknowledges actual worker exit; until
                    // then retain active reservation despite cancellation.
                    active=null;
                    if(closed||ticket!=epoch)return;
                    if(error!=null){cb.accept(new Result(Status.FAILED,null));return;}
                    Optional<HybridProposal> proposal=HybridProposal.parse(text);
                    cb.accept(proposal.map(x->new Result(Status.PROPOSAL,x)).orElseGet(()->new Result(Status.INVALID_FINAL,null)));
                }
            }));
        }catch(RuntimeException ex){active=null;cb.accept(new Result(Status.FAILED,null));}
    }
    synchronized void cancel(){epoch++;Request req=active;if(req!=null)req.cancel();}
    synchronized void close(){closed=true;cancel();}
}
