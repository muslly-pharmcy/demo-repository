package com.musaly.secretary;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

public class ConversationSessionTest {
    // Synthetic test double, not an actual LLM or inference result.
    private static final class Fixture implements ConversationSession.LocalModel {
        ConversationSession.ModelState state = ConversationSession.ModelState.READY;
        ConversationSession.Result result = new ConversationSession.Result(ConversationSession.Completion.FINAL, "مسودة اختبار");
        List<ConversationSession.Message> seen;
        int calls;
        public ConversationSession.ModelState state() {return state;}
        public ConversationSession.Result generateFinal(List<ConversationSession.Message> prompt, ConversationSession.Cancellation c) {
            seen=prompt; calls++; return result;
        }
    }
    private static ConversationSession.Status send(ConversationSession s,String text) {return s.run(s.begin(text)).status;}
    @Test public void readinessHonest() {
        Fixture f=new Fixture(); ConversationSession s=new ConversationSession(f);
        assertEquals(ConversationSession.Status.MODEL_UNAVAILABLE,new ConversationSession(null).begin("مرحبا").status);
        f.state=ConversationSession.ModelState.NOT_LOADED;
        assertEquals(ConversationSession.Status.MODEL_NOT_LOADED,s.begin("مرحبا").status);
        f.state=ConversationSession.ModelState.LOADING;
        assertEquals(ConversationSession.Status.MODEL_LOADING,s.begin("مرحبا").status);
        assertEquals(0,f.calls); assertTrue(s.history().isEmpty());
    }
    @Test public void explicitSendAndNoRetry() {
        Fixture f=new Fixture(); ConversationSession s=new ConversationSession(f);
        ConversationSession.Turn t=s.begin("كيف أنظم يومي؟");
        assertEquals(0,f.calls); assertTrue(s.busy());
        assertEquals(ConversationSession.Status.BUSY,s.begin("أضف هذه").status);
        assertEquals(ConversationSession.Status.DRAFT,s.run(t).status);
        assertEquals(ConversationSession.Status.FAILED,s.run(t).status);
        assertEquals(1,f.calls); assertFalse(s.busy());
    }
    @Test public void followupActualPriorFinalAndConstraints() {
        Fixture f=new Fixture(); ConversationSession s=new ConversationSession(f);
        f.result=new ConversationSession.Result(ConversationSession.Completion.FINAL,"ابدأ مراجعة الملفات");
        assertEquals(ConversationSession.Status.DRAFT,send(s,"معي ساعة وميزانيتي صفر"));
        f.result=new ConversationSession.Result(ConversationSession.Completion.FINAL,"هذه مسودة خطة");
        assertEquals(ConversationSession.Status.DRAFT,send(s,"خلّي المراجعة بكرة"));
        assertEquals(4,f.seen.size()); assertEquals(ConversationSession.Role.SYSTEM,f.seen.get(0).role);
        assertTrue(f.seen.get(0).text.contains("القيود غير المعدلة"));
        assertTrue(f.seen.get(0).text.contains("لا تدّع"));
        assertEquals("معي ساعة وميزانيتي صفر",f.seen.get(1).text);
        assertEquals("ابدأ مراجعة الملفات",f.seen.get(2).text);
        assertEquals("خلّي المراجعة بكرة",f.seen.get(3).text);
    }
    @Test public void rejectIncompleteAndStructuredReasoning() {
        Fixture f=new Fixture(); ConversationSession s=new ConversationSession(f);
        f.result=new ConversationSession.Result(ConversationSession.Completion.INCOMPLETE,"partial");
        assertNull(f.result.finalText);
        assertEquals(ConversationSession.Status.INCOMPLETE,send(s,"مختصر"));
        f.result=new ConversationSession.Result(ConversationSession.Completion.FINAL,"<THINK>hidden</think>answer");
        assertEquals(ConversationSession.Status.INVALID_FINAL,send(s,"مختصر"));
        f.result=new ConversationSession.Result(ConversationSession.Completion.FINAL,"<tool_call>{}</tool_call>");
        assertEquals(ConversationSession.Status.INVALID_FINAL,send(s,"مختصر"));
        assertTrue(s.history().isEmpty());
    }
    @Test public void limitsAndClear() {
        Fixture f=new Fixture(); ConversationSession s=new ConversationSession(f);
        for(int i=0;i<7;i++) assertEquals(ConversationSession.Status.DRAFT,send(s,"test "+i));
        assertEquals(8,s.history().size());
        ConversationSession.Turn t=s.begin("next");
        assertTrue(t.earlierContextOmitted); s.cancel();
        assertEquals(ConversationSession.Status.CANCELLED,s.run(t).status);
        s.clear(); assertTrue(s.history().isEmpty());
        assertFalse(s.begin("new").earlierContextOmitted);
    }
    @Test public void inputBoundsAndBadUnicode() {
        Fixture f=new Fixture(); ConversationSession s=new ConversationSession(f);
        assertEquals(ConversationSession.Status.EMPTY,s.begin("   ").status);
        assertEquals(ConversationSession.Status.TOO_LONG,s.begin("x".repeat(1201)).status);
        assertEquals(ConversationSession.Status.TOO_LONG,s.begin("\uD800").status);
        assertEquals(0,f.calls);
        f.result=new ConversationSession.Result(ConversationSession.Completion.FINAL,"x".repeat(2401));
        assertEquals(ConversationSession.Status.INVALID_FINAL,send(s,"foo"));
    }
    @Test public void completePairsOnlyAndContextBound() {
        Fixture f=new Fixture(); ConversationSession s=new ConversationSession(f);
        f.result=new ConversationSession.Result(ConversationSession.Completion.FINAL,"a".repeat(1800));
        assertEquals(ConversationSession.Status.DRAFT,send(s,"x".repeat(1000)));
        ConversationSession.Turn t=s.begin("y".repeat(1000));
        assertTrue(t.earlierContextOmitted);
        assertEquals(ConversationSession.Status.DRAFT,s.run(t).status);
        assertEquals(2,f.seen.size());
        int chars=0; for (ConversationSession.Message m:f.seen) chars+=m.text.length();
        assertTrue(chars<=ConversationSession.MAX_CONTEXT_CHARS);
    }
    @Test public void clearDuringGenerationDiscardsAndSerializes() throws Exception {
        CountDownLatch entered=new CountDownLatch(1), finish=new CountDownLatch(1);
        ConversationSession.LocalModel model=new ConversationSession.LocalModel() {
            public ConversationSession.ModelState state(){return ConversationSession.ModelState.READY;}
            public ConversationSession.Result generateFinal(List<ConversationSession.Message> p,ConversationSession.Cancellation c){
                entered.countDown();
                try {if(!finish.await(2,TimeUnit.SECONDS)) throw new IllegalStateException();} catch(InterruptedException e){throw new IllegalStateException(e);}
                assertTrue(c.isRequested());
                return new ConversationSession.Result(ConversationSession.Completion.FINAL,"late");
            }
        };
        ConversationSession s=new ConversationSession(model);
        ConversationSession.Turn started=s.begin("مهمة");
        AtomicReference<ConversationSession.Turn> out=new AtomicReference<>();
        Thread worker=new Thread(()->out.set(s.run(started))); worker.start();
        assertTrue(entered.await(2,TimeUnit.SECONDS)); s.clear();
        assertTrue(s.history().isEmpty()); assertEquals(ConversationSession.Status.BUSY,s.begin("new").status);
        finish.countDown(); worker.join(2500); assertFalse(worker.isAlive());
        assertEquals(ConversationSession.Status.CANCELLED,out.get().status);
        assertFalse(s.busy()); assertTrue(s.history().isEmpty());
    }
    @Test public void stateChangesBeforeRunAndFailureNoLeak() {
        Fixture f=new Fixture(); ConversationSession s=new ConversationSession(f);
        ConversationSession.Turn t=s.begin("test"); f.state=ConversationSession.ModelState.NOT_LOADED;
        assertEquals(ConversationSession.Status.FAILED,s.run(t).status);
        assertEquals(0,f.calls); assertTrue(s.history().isEmpty());
        f.state=ConversationSession.ModelState.READY;
        f.result=new ConversationSession.Result(ConversationSession.Completion.FAILED,"sensitive");
        ConversationSession.Turn fail=s.run(s.begin("another"));
        assertNull(fail.text); assertTrue(s.history().isEmpty());
    }
    @Test public void staleUiCallbackAfterClear() {
        Fixture f=new Fixture(); ConversationSession s=new ConversationSession(f);
        ConversationSession.Turn result=s.run(s.begin("مرحبا"));
        assertTrue(s.isCurrentDraft(result)); s.clear();
        assertFalse(s.isCurrentDraft(result));
    }
    @Test public void immutableSnapshotsNoAutomaticPersistence() {
        Fixture f=new Fixture(); ConversationSession s=new ConversationSession(f);
        assertEquals(ConversationSession.Status.DRAFT,send(s,"مراجعة اليوم"));
        try{s.history().clear(); throw new AssertionError("mutable");}catch(UnsupportedOperationException expected){}
        try{f.seen.clear();throw new AssertionError("mutable");}catch(UnsupportedOperationException expected){}
        assertTrue(new ConversationSession(f).history().isEmpty());
    }
}
