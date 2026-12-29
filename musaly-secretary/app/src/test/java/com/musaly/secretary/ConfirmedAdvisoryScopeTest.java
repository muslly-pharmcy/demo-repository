package com.musaly.secretary;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;

public class ConfirmedAdvisoryScopeTest {
    private static ConfirmedPlanningContext.Confirmed confirmed(){
        ConfirmedPlanningContext c=new ConfirmedPlanningContext();
        List<ManualPlanInput.Entry> rows=new ArrayList<>();
        int[] mins={10,25,40};
        for(int i=0;i<mins.length;i++)rows.add(new ManualPlanInput.Entry("PRIVATE-ID-"+i,"PRIVATE-TITLE-"+i,Integer.toString(mins[i]),ManualPlanInput.Priority.NORMAL,false));
        return c.confirm(c.prepare(rows,"09:30","10:30","3"));
    }
    private static final class Fixture implements ConversationSession.LocalModel {
        List<ConversationSession.Message> prompt;
        boolean approved=true;
        public boolean supportsConfirmedPlanningFacts(){return approved;}
        public ConversationSession.ModelState state(){return ConversationSession.ModelState.READY;}
        public ConversationSession.Result generateFinal(List<ConversationSession.Message> p,ConversationSession.Cancellation c){
            prompt=p;
            return new ConversationSession.Result(ConversationSession.Completion.FINAL,"مسودة");
        }
    }
    @Test public void defaultOffAndNullGate(){
        Fixture f=new Fixture();ConversationSession s=new ConversationSession(f);
        assertEquals(ConversationSession.Status.DRAFT,s.run(s.begin("ترتيب")).status);
        assertFalse(f.prompt.get(0).text.contains("حقائق رقمية"));
        assertFalse(s.history().get(1).planningFactsIncluded);
        ConversationSession unavailable=new ConversationSession(null);
        unavailable.setPlanningFacts(confirmed().numericFacts);
        assertEquals(ConversationSession.Status.MODEL_UNAVAILABLE,unavailable.begin("ترتيب").status);
    }
    @Test public void explicitFactsNumericOnlyAndBounded(){
        Fixture f=new Fixture();ConversationSession s=new ConversationSession(f);
        ConfirmedPlanningContext.NumericFacts facts=confirmed().numericFacts;
        assertTrue(s.setPlanningFacts(facts));assertNull(f.prompt);
        assertEquals(ConversationSession.Status.DRAFT,s.run(s.begin("س".repeat(1200))).status);
        String system=f.prompt.get(0).text;
        assertTrue(system.contains("الوقت المتاح=60"));assertTrue(system.contains("عدد المهام=3"));
        assertTrue(system.contains("مجموع المدد=75"));assertTrue(system.contains("بين 10 و40"));
        assertFalse(system.contains("PRIVATE"));assertFalse(system.contains("09:30"));
        assertEquals(2,s.history().size());assertTrue(s.history().get(1).planningFactsIncluded);assertEquals(ConversationSession.Role.USER,s.history().get(0).role);
        int size=0;for(ConversationSession.Message m:f.prompt)size+=m.text.length();
        assertTrue(size<=ConversationSession.MAX_CONTEXT_CHARS);
    }
    @Test public void changedSnapshotAndOptOutInvalidateOldFactsAndPendingReplies(){
        Fixture f=new Fixture();ConversationSession s=new ConversationSession(f);
        ConfirmedPlanningContext.NumericFacts old=confirmed().numericFacts;
        s.setPlanningFacts(old);s.run(s.begin("ترتيب"));
        ConversationSession.Turn pending=s.begin("عدل");
        assertTrue(s.setPlanningFacts(confirmed().numericFacts));assertTrue(s.history().isEmpty());
        assertEquals(ConversationSession.Status.CANCELLED,s.run(pending).status);
        s.setPlanningFacts(null);s.run(s.begin("عادي"));assertFalse(f.prompt.get(0).text.contains("حقائق رقمية"));
        s.setPlanningFacts(old);s.clear();s.run(s.begin("جديد"));
        assertFalse(f.prompt.get(0).text.contains("حقائق رقمية"));
    }
    @Test public void unqualifiedReadyProviderCannotReceiveFactsButNormalChatWorks(){
        final int[] calls={0};
        ConversationSession.LocalModel legacy=new ConversationSession.LocalModel(){
            public ConversationSession.ModelState state(){return ConversationSession.ModelState.READY;}
            public ConversationSession.Result generateFinal(List<ConversationSession.Message> p,ConversationSession.Cancellation c){
                calls[0]++;assertFalse(p.get(0).text.contains("حقائق رقمية"));
                return new ConversationSession.Result(ConversationSession.Completion.FINAL,"مسودة");
            }
        };
        ConversationSession s=new ConversationSession(legacy);
        s.setPlanningFacts(confirmed().numericFacts);
        assertEquals(ConversationSession.Status.PLANNING_CONTEXT_UNAVAILABLE,s.begin("ترتيب").status);
        assertEquals(0,calls[0]);assertTrue(s.history().isEmpty());assertFalse(s.busy());
        s.setPlanningFacts(null);
        assertEquals(ConversationSession.Status.DRAFT,s.run(s.begin("ترتيب")).status);
        assertEquals(1,calls[0]);assertFalse(s.history().get(1).planningFactsIncluded);
    }
    @Test public void qualificationRevokedBeforeRunDoesNotGenerateOrCommit(){
        Fixture f=new Fixture();ConversationSession s=new ConversationSession(f);
        s.setPlanningFacts(confirmed().numericFacts);
        ConversationSession.Turn pending=s.begin("ترتيب");
        f.approved=false;
        assertEquals(ConversationSession.Status.PLANNING_CONTEXT_UNAVAILABLE,s.run(pending).status);
        assertNull(f.prompt);assertTrue(s.history().isEmpty());assertFalse(s.busy());
    }
    @Test public void revocationDuringGenerationDiscardsReplyWithoutFactsBadge(){
        final boolean[] approved={true};
        ConversationSession.LocalModel revocable=new ConversationSession.LocalModel(){
            public ConversationSession.ModelState state(){return ConversationSession.ModelState.READY;}
            public boolean supportsConfirmedPlanningFacts(){return approved[0];}
            public ConversationSession.Result generateFinal(List<ConversationSession.Message> p,ConversationSession.Cancellation c){
                approved[0]=false;
                return new ConversationSession.Result(ConversationSession.Completion.FINAL,"مسودة");
            }
        };
        ConversationSession s=new ConversationSession(revocable);
        s.setPlanningFacts(confirmed().numericFacts);
        assertEquals(ConversationSession.Status.PLANNING_CONTEXT_UNAVAILABLE,s.run(s.begin("ترتيب")).status);
        assertTrue(s.history().isEmpty());assertFalse(s.busy());
    }
}
