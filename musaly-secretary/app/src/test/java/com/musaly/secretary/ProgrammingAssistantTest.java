package com.musaly.secretary;
import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class ProgrammingAssistantTest {
    static class Fake implements ConversationSession.LocalModel {
        List<ConversationSession.Message> seen;
        public ConversationSession.ModelState state(){return ConversationSession.ModelState.READY;}
        public ConversationSession.Result generateFinal(List<ConversationSession.Message> prompt,ConversationSession.Cancellation c){
            seen=prompt;
            return new ConversationSession.Result(ConversationSession.Completion.FINAL,"مسودة: print(2 + 3)");
        }
    }
    @Test public void programmingDoesNotRouteTaskKeywordsToActions(){
        for(String raw:List.of("أضف مهمة","احذف المهمة","print('أضف مهمة')","SQL SELECT 2","اشرح Python"))
            assertEquals(UnifiedRequestRouter.Kind.CHAT,UnifiedRequestRouter.routeProgramming(raw).kind);
        assertEquals(UnifiedRequestRouter.Kind.INVALID,UnifiedRequestRouter.routeProgramming(" ").kind);
        assertEquals(UnifiedRequestRouter.Kind.INVALID,UnifiedRequestRouter.routeProgramming("x".repeat(1201)).kind);
    }
    @Test public void programmingClearsPersonalContextAndNeverIncludesNotes(){
        Fake model=new Fake();ConversationSession s=new ConversationSession(model);
        assertEquals(ConversationSession.Status.DRAFT,s.run(s.begin("مهمة شخصية خاصة","PrivateTestNote")).status);
        assertEquals(2,s.history().size());
        assertTrue(s.setPurpose(ConversationSession.Purpose.PROGRAMMING));assertTrue(s.history().isEmpty());
        assertEquals(ConversationSession.Status.DRAFT,s.run(s.begin("اكتب دالة Python","PrivateTestNote")).status);
        assertEquals(2,model.seen.size());
        assertTrue(model.seen.get(0).text.contains("Python"));
        assertTrue(model.seen.get(0).text.contains("لا تدّع تشغيل الكود"));
        assertFalse(model.seen.stream().anyMatch(m->m.text.contains("PrivateTestNote")||m.text.contains("مهمة شخصية خاصة")));
        assertEquals("اكتب دالة Python",model.seen.get(1).text);
        assertTrue(s.setPurpose(ConversationSession.Purpose.PERSONAL));assertTrue(s.history().isEmpty());
        s.run(s.begin("ملخص"));
        assertFalse(model.seen.get(0).text.contains("Python"));
    }
    @Test public void noPurposeChangeDuringGeneration(){
        Fake m=new Fake();ConversationSession s=new ConversationSession(m);
        ConversationSession.Turn t=s.begin("اختبار");
        assertFalse(s.setPurpose(ConversationSession.Purpose.PROGRAMMING));
        assertEquals(ConversationSession.Purpose.PERSONAL,s.purpose());
        s.run(t);assertTrue(s.setPurpose(ConversationSession.Purpose.PROGRAMMING));
    }
    @Test public void codeLooksLikeActionButIsOnlyAConversationDraft(){
        Fake m=new Fake();ConversationSession s=new ConversationSession(m);
        assertTrue(s.setPurpose(ConversationSession.Purpose.PROGRAMMING));
        ConversationSession.Turn t=s.run(s.begin("اشرح الأمر فقط"));
        assertEquals(ConversationSession.Status.DRAFT,t.status);
        assertEquals("مسودة: print(2 + 3)",t.text);
        assertEquals(2,s.history().size());
        assertNull(UnifiedRequestRouter.routeProgramming("أضف مهمة").local);
    }
}