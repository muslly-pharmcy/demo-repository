package com.musaly.secretary;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.List;
import java.util.ArrayDeque;
import java.util.Objects;

public class AgendaRestoreTransactionTest {
    private static final String ID="550e8400-e29b-41d4-a716-446655440001";
    private static final String ID2="550e8400-e29b-41d4-a716-446655440002";
    private static final String V2=ID+"\tfalse\tfalse\t\t\t0\tمهمة: محلي";
    private static Draft row(String id,String text){Draft d=new Draft(false,text,false);d.id=id;return d;}
    private static AgendaRestoreTransaction.Snapshot original(){
        return new AgendaRestoreTransaction.Snapshot(V2,Agenda.encode(List.of(row(ID,"محلي"))));
    }
    private static AgendaRestoreTransaction.Snapshot snapshot(Draft... rows){
        String canonical=Agenda.encode(List.of(rows));
        return new AgendaRestoreTransaction.Snapshot(canonical,canonical);
    }
    enum Mode { OK, FAIL_UNCHANGED, FAIL_AFTER_WRITE, FAIL_PARTIAL, LYING_SUCCESS, STALE, THROW_AFTER_WRITE, READBACK_UNAVAILABLE }
    static final class FakeStore implements AgendaRestoreTransaction.Store {
        AgendaRestoreTransaction.Snapshot state=original();
        final ArrayDeque<Mode> modes=new ArrayDeque<>();
        int writes, reads; boolean noRead;
        @Override public AgendaRestoreTransaction.Snapshot read(){reads++;if(noRead)throw new IllegalStateException("unavailable");return state;}
        @Override public AgendaRestoreTransaction.WriteResult compareAndWrite(AgendaRestoreTransaction.Snapshot expected, AgendaRestoreTransaction.Snapshot replacement){
            writes++;
            if(!Objects.equals(expected.raw,state.raw)||!Objects.equals(expected.canonical,state.canonical))return AgendaRestoreTransaction.WriteResult.STALE;
            Mode mode=modes.isEmpty()?Mode.OK:modes.remove();
            switch(mode) {
                case STALE: return AgendaRestoreTransaction.WriteResult.STALE;
                case FAIL_UNCHANGED: return AgendaRestoreTransaction.WriteResult.FAILED;
                case FAIL_AFTER_WRITE: state=replacement;return AgendaRestoreTransaction.WriteResult.FAILED;
                case FAIL_PARTIAL: state=new AgendaRestoreTransaction.Snapshot(replacement.raw,expected.canonical);return AgendaRestoreTransaction.WriteResult.FAILED;
                case LYING_SUCCESS: return AgendaRestoreTransaction.WriteResult.COMMITTED;
                case THROW_AFTER_WRITE: state=replacement;throw new IllegalStateException("uncertain write");
                case READBACK_UNAVAILABLE: state=replacement;noRead=true;return AgendaRestoreTransaction.WriteResult.COMMITTED;
                default: state=replacement;return AgendaRestoreTransaction.WriteResult.COMMITTED;
            }
        }
    }
    private static void same(AgendaRestoreTransaction.Snapshot a,AgendaRestoreTransaction.Snapshot b){
        assertEquals(a.raw,b.raw);assertEquals(a.canonical,b.canonical);
    }
    private static AgendaRestoreTransaction.Preview preview(AgendaRestoreTransaction tx){
        return tx.preview(List.of(row(ID2,"مستعاد")));
    }
    @Test public void previewIsReadOnlyAndConfirmedCandidateIsIndependentOfInputMutation(){
        FakeStore store=new FakeStore(); AgendaRestoreTransaction tx=new AgendaRestoreTransaction(store);
        Draft incoming=row(ID2,"مستعاد"); AgendaRestoreTransaction.Preview p=tx.preview(List.of(incoming));
        assertEquals(1,p.additions); assertEquals(0,store.writes);same(original(),store.state);
        incoming.text="تعديل لاحق";
        assertEquals(AgendaRestoreTransaction.Result.APPLIED,tx.confirm(p));
        assertEquals(1,store.writes);same(snapshot(row(ID,"محلي"),row(ID2,"مستعاد")),store.state);
        assertEquals(AgendaRestoreTransaction.Result.REJECTED,tx.confirm(p));assertEquals(1,store.writes);
    }
    @Test public void staleRawOrCanonicalPreimageAndForeignTokenNeverWrite(){
        FakeStore store=new FakeStore(); AgendaRestoreTransaction tx=new AgendaRestoreTransaction(store);
        AgendaRestoreTransaction.Preview p=preview(tx);
        store.state=new AgendaRestoreTransaction.Snapshot(original().canonical,original().canonical);
        assertEquals(AgendaRestoreTransaction.Result.STALE,tx.confirm(p));assertEquals(0,store.writes);
        p=preview(tx); store.state=new AgendaRestoreTransaction.Snapshot(store.state.raw,Agenda.encode(List.of(row(ID,"تعديل"))));
        assertEquals(AgendaRestoreTransaction.Result.STALE,tx.confirm(p));assertEquals(0,store.writes);
        store.state=original();p=preview(tx);
        AgendaRestoreTransaction outsider=new AgendaRestoreTransaction(store);
        assertEquals(AgendaRestoreTransaction.Result.REJECTED,outsider.confirm(p));assertEquals(0,store.writes);
    }
    @Test public void duplicateRestoreIsNoopAndKeepsExactLegacyRaw(){
        FakeStore store=new FakeStore(); AgendaRestoreTransaction tx=new AgendaRestoreTransaction(store);
        AgendaRestoreTransaction.Preview p=tx.preview(List.of(row(ID,"محلي")));
        assertEquals(0,p.additions);assertEquals(AgendaRestoreTransaction.Result.NO_CHANGE,tx.confirm(p));
        assertEquals(0,store.writes);same(original(),store.state);
    }
    @Test public void failedWriteWithNoChangeAndFalseSuccessNeverReportApplied(){
        for(Mode mode:List.of(Mode.FAIL_UNCHANGED,Mode.LYING_SUCCESS)){
            FakeStore store=new FakeStore();store.modes.add(mode);
            AgendaRestoreTransaction tx=new AgendaRestoreTransaction(store);
            assertEquals(AgendaRestoreTransaction.Result.FAILED_UNCHANGED,tx.confirm(preview(tx)));
            same(original(),store.state);assertEquals(1,store.writes);assertFalse(tx.isFrozen());
        }
    }
    @Test public void failureAfterWritingRollsBackExactLegacyRawOnlyIfReadbackProven(){
        for(Mode mode:List.of(Mode.FAIL_AFTER_WRITE,Mode.THROW_AFTER_WRITE)){
            FakeStore store=new FakeStore();store.modes.add(mode);store.modes.add(Mode.OK);
            AgendaRestoreTransaction tx=new AgendaRestoreTransaction(store);
            assertEquals(AgendaRestoreTransaction.Result.ROLLED_BACK,tx.confirm(preview(tx)));
            same(original(),store.state);assertEquals(2,store.writes);assertFalse(tx.isFrozen());
        }
    }
    @Test public void failedRollbackOrUncertainReadbackFreezesAndNeverRetries(){
        for(Mode mode:List.of(Mode.FAIL_AFTER_WRITE,Mode.FAIL_PARTIAL,Mode.READBACK_UNAVAILABLE)){
            FakeStore store=new FakeStore();store.modes.add(mode);store.modes.add(Mode.FAIL_UNCHANGED);
            AgendaRestoreTransaction tx=new AgendaRestoreTransaction(store);
            AgendaRestoreTransaction.Preview p=preview(tx), second=preview(tx);
            assertEquals(AgendaRestoreTransaction.Result.HOLD,tx.confirm(p));assertTrue(tx.isFrozen());
            int count=store.writes; assertEquals(mode==Mode.FAIL_AFTER_WRITE?2:1,count);
            assertEquals(AgendaRestoreTransaction.Result.HOLD,tx.confirm(second));assertEquals(count,store.writes);
        }
    }
    @Test public void compareAndWriteStaleContractNeverRetries(){
        FakeStore store=new FakeStore();store.modes.add(Mode.STALE); AgendaRestoreTransaction tx=new AgendaRestoreTransaction(store);
        AgendaRestoreTransaction.Preview p=preview(tx);
        assertEquals(AgendaRestoreTransaction.Result.STALE,tx.confirm(p));
        assertEquals(1,store.writes); assertEquals(AgendaRestoreTransaction.Result.REJECTED,tx.confirm(p));
        assertEquals(1,store.writes);same(original(),store.state);
    }
    @Test public void invalidProjectOrInvalidStoreNeverMakesWrites(){
        FakeStore store=new FakeStore(); AgendaRestoreTransaction tx=new AgendaRestoreTransaction(store);
        Draft incoming=row(ID2,"مستعاد");incoming.project="غير موثّق";
        try{tx.preview(List.of(incoming));fail("accepted unverified project");}catch(IllegalArgumentException expected){}
        assertEquals(0,store.writes);assertFalse(tx.isFrozen());
        store.state=new AgendaRestoreTransaction.Snapshot(V2,Agenda.encode(List.of(row(ID,"مختلف"))));
        try{preview(tx);fail("accepted inconsistent store");}catch(IllegalStateException expected){}
        assertTrue(tx.isFrozen());assertEquals(0,store.writes);
    }

    @Test public void preimageMustBeCanonicalV2OrV3AndCannotBeMissing(){
        for(String raw:new String[]{null,V2+"\n",V2.replace("\tfalse\t","\tFALSE\t")}){
            FakeStore store=new FakeStore();
            store.state=new AgendaRestoreTransaction.Snapshot(raw,original().canonical);
            AgendaRestoreTransaction tx=new AgendaRestoreTransaction(store);
            try{preview(tx);fail("unsafe preimage accepted");}catch(IllegalStateException expected){}
            assertTrue(tx.isFrozen());assertEquals(0,store.writes);
        }
    }
    @Test public void rollbackClaimWithoutMatchingReadbackIsHold(){
        FakeStore store=new FakeStore();store.modes.add(Mode.FAIL_AFTER_WRITE);store.modes.add(Mode.LYING_SUCCESS);
        AgendaRestoreTransaction tx=new AgendaRestoreTransaction(store);
        assertEquals(AgendaRestoreTransaction.Result.HOLD,tx.confirm(preview(tx)));
        assertTrue(tx.isFrozen());assertEquals(2,store.writes);
    }
}
