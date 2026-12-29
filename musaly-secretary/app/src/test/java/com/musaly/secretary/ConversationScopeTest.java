package com.musaly.secretary;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.List;

public class ConversationScopeTest {
    // Synthetic pure-session test double; no actual model or Android networking.
    private static final String REPLY="مسودة ".repeat(120).trim();
    private static final String USER="رسالة ".repeat(180).trim();
    private static ConversationSession session(){
        return new ConversationSession(new ConversationSession.LocalModel(){
            public ConversationSession.ModelState state(){return ConversationSession.ModelState.READY;}
            public ConversationSession.Result generateFinal(List<ConversationSession.Message> prompt,ConversationSession.Cancellation c){
                return new ConversationSession.Result(ConversationSession.Completion.FINAL,REPLY);
            }
        });
    }
    private static ConversationSession.Turn send(ConversationSession s,String text){
        return s.run(s.begin(text));
    }
    @Test public void nullModelGatePublishesNothing(){
        ConversationSession s=new ConversationSession(null);
        assertEquals(ConversationSession.Status.MODEL_UNAVAILABLE,s.begin("مرحبا").status);
        assertTrue(s.history().isEmpty());
    }
    @Test public void omissionIsPerAssistantMessageAndIndependentOfReplyText(){
        ConversationSession s=session();
        for(int i=0;i<3;i++) assertEquals(ConversationSession.Status.DRAFT,send(s,USER).status);
        List<ConversationSession.Message> history=s.history();
        assertFalse(history.get(1).earlierContextOmitted);
        assertFalse(history.get(4).earlierContextOmitted);
        assertTrue(history.get(5).earlierContextOmitted);
        assertEquals(REPLY,history.get(1).text);
        assertEquals(REPLY,history.get(5).text);
    }
    @Test public void clearDiscardsPendingDraftAndResetsScope(){
        ConversationSession s=session();
        for(int i=0;i<3;i++) assertEquals(ConversationSession.Status.DRAFT,send(s,USER).status);
        assertTrue(s.history().get(5).earlierContextOmitted);
        ConversationSession.Turn pending=s.begin("طلب");
        s.clear();
        assertEquals(ConversationSession.Status.CANCELLED,s.run(pending).status);
        assertTrue(s.history().isEmpty());
        assertEquals(ConversationSession.Status.DRAFT,send(s,"من جديد").status);
        assertFalse(s.history().get(1).earlierContextOmitted);
    }
}
