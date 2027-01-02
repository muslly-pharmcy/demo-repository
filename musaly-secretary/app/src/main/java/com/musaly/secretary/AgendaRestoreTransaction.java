package com.musaly.secretary;

import java.util.List;
import java.util.Objects;

/** Agenda-only restore coordinator. No file, Android, network, or persistence implementation. */
final class AgendaRestoreTransaction {
    enum WriteResult { COMMITTED, STALE, FAILED }
    enum Result { APPLIED, NO_CHANGE, STALE, REJECTED, FAILED_UNCHANGED, ROLLED_BACK, HOLD }

    /** Exact persisted raw bytes as decoded text and corresponding canonical current agenda. */
    static final class Snapshot {
        final String raw,canonical;
        Snapshot(String raw,String canonical){this.raw=raw;this.canonical=canonical;}
        private boolean matches(Snapshot other){
            return other!=null && Objects.equals(raw,other.raw) && Objects.equals(canonical,other.canonical);
        }
    }

    /** Required storage contract, not implemented by this coordinator.
     * read must prove durable raw and current canonical state together, not a cached preference.
     * compareAndWrite must atomically compare BOTH values, never write on STALE, and make
     * COMMITTED mean durable commit and matching current state. FAILED or exceptions may be
     * uncertain. The rollback uses the same atomic compare-and-write contract.
     * If the target cannot meet this contract, it must not be wired to the coordinator.
     */
    interface Store {
        Snapshot read();
        WriteResult compareAndWrite(Snapshot expected,Snapshot replacement);
    }

    /** Private immutable candidate and preimage, bound to this coordinator.
     * The consumed flag is changed once under the coordinator monitor.
     */
    static final class Preview {
        final int additions;
        private final AgendaRestoreTransaction owner;
        private final Snapshot before, candidate;
        private boolean consumed;
        private Preview(AgendaRestoreTransaction owner,Snapshot before,Snapshot candidate,int additions){
            this.owner=owner;this.before=before;this.candidate=candidate;this.additions=additions;
        }
    }

    private final Store store;
    private boolean frozen;
    AgendaRestoreTransaction(Store store){this.store=Objects.requireNonNull(store);}

    synchronized Preview preview(List<Draft> restored){
        if(frozen) throw new IllegalStateException("restore is frozen pending recovery");
        final Snapshot before;
        final List<Draft> current;
        try {
            before=store.read();
            if(before==null || before.raw==null || before.canonical==null)
                throw new IllegalStateException("no exact preimage");
            current=AgendaArchive.validated(before.raw);
            // Reuse strict Unicode and duplicate-ID validation, even for local-only project rows.
            String canonical=Agenda.encode(AgendaArchive.merge(current,List.of()));
            if(!canonical.equals(before.canonical))
                throw new IllegalStateException("preimage and canonical agenda differ");
        } catch(RuntimeException e) {
            frozen=true;
            throw new IllegalStateException("preimage cannot be verified; restore frozen",e);
        }
        // Incoming invalid/conflicting/unknown-project rows fail without freezing a healthy store.
        List<Draft> merged=AgendaArchive.merge(current,restored);
        String candidate=Agenda.encode(merged);
        return new Preview(this,before,new Snapshot(candidate,candidate),merged.size()-current.size());
    }

    synchronized Result confirm(Preview preview){
        if(frozen) return Result.HOLD;
        if(preview==null || preview.owner!=this || preview.consumed) return Result.REJECTED;
        preview.consumed=true;
        final Snapshot now;
        try {now=store.read();}
        catch(RuntimeException e){return hold();}
        if(now==null || now.raw==null || now.canonical==null) return hold();
        if(!preview.before.matches(now)) return Result.STALE;
        // A duplicate-only restore never rewrites the old canonical v2 persistence representation.
        if(preview.additions==0) return Result.NO_CHANGE;

        WriteResult result;
        try {result=store.compareAndWrite(preview.before,preview.candidate);}
        catch(RuntimeException e){result=WriteResult.FAILED;}
        if(result==WriteResult.STALE) return Result.STALE;

        final Snapshot observed;
        try {observed=store.read();}
        catch(RuntimeException e){return hold();}
        if(preview.before.matches(observed)) return Result.FAILED_UNCHANGED;
        if(!preview.candidate.matches(observed)) return hold(); // no overwrite of third/partial state
        if(result==WriteResult.COMMITTED) return Result.APPLIED;

        // Failed or uncertain write left precisely our candidate. Attempt exactly one guarded
        // rollback. A failed/unverifiable rollback must freeze; no retry and no success claim.
        final WriteResult rollback;
        try {rollback=store.compareAndWrite(preview.candidate,preview.before);}
        catch(RuntimeException e){return hold();}
        if(rollback!=WriteResult.COMMITTED) return hold();
        try {
            if(preview.before.matches(store.read())) return Result.ROLLED_BACK;
        } catch(RuntimeException e){return hold();}
        return hold();
    }
    private Result hold(){frozen=true;return Result.HOLD;}
    synchronized boolean isFrozen(){return frozen;}
}
