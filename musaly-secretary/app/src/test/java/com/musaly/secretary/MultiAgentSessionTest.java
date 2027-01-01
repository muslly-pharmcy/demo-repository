package com.musaly.secretary;
import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class MultiAgentSessionTest {
  static class Fake implements ConversationSession.LocalModel {
    int calls; ConversationSession session; boolean cancelAfterFirst,failReview,invalidFirst;
    String first="مسودة أولى"; String second="مسودة راجعها المختص";
    List<ConversationSession.Message> review;
    public ConversationSession.ModelState state(){return ConversationSession.ModelState.READY;}
    public ConversationSession.Result generateFinal(List<ConversationSession.Message> p,ConversationSession.Cancellation c){
      calls++;
      if(calls==1){
        if(cancelAfterFirst)session.cancel();
        return new ConversationSession.Result(ConversationSession.Completion.FINAL,invalidFirst?"<think>private":first);
      }
      review=p;
      return failReview?new ConversationSession.Result(ConversationSession.Completion.FAILED,null):
        new ConversationSession.Result(ConversationSession.Completion.FINAL,second);
    }
  }
  static ConversationSession team(Fake f){
    ConversationSession s=new ConversationSession(f);f.session=s;
    assertTrue(s.setTeamMode(ConversationSession.TeamMode.SPECIALIST_AND_REVIEWER));
    return s;
  }
  @Test public void twoRealInvocationsOnlyReviewedDraftVisible(){
    Fake f=new Fake();ConversationSession s=team(f);
    ConversationSession.Turn r=s.run(s.begin("رتب مهمة مدتها خمس دقائق"));
    assertEquals(2,f.calls);assertEquals(ConversationSession.Status.DRAFT,r.status);
    assertTrue(r.twoRoleDraft);assertEquals(f.second,r.text);
    assertEquals(2,s.history().size());assertEquals(f.second,s.history().get(1).text);
    assertTrue(f.review.get(0).text.contains("مراجع تخطيط"));
    assertEquals(ConversationSession.Role.ASSISTANT,f.review.get(f.review.size()-2).role);
    assertEquals(f.first,f.review.get(f.review.size()-2).text);
  }
  @Test public void noReviewerOnInvalidCandidate(){
    Fake f=new Fake();f.invalidFirst=true;ConversationSession s=team(f);
    assertEquals(ConversationSession.Status.INVALID_FINAL,s.run(s.begin("رتب يومي")).status);
    assertEquals(1,f.calls);assertTrue(s.history().isEmpty());
  }
  @Test public void reviewerFailureDoesNotPublishUnreviewedDraft(){
    Fake f=new Fake();f.failReview=true;ConversationSession s=team(f);
    assertEquals(ConversationSession.Status.FAILED,s.run(s.begin("رتب يومي")).status);
    assertEquals(2,f.calls);assertTrue(s.history().isEmpty());
  }
  @Test public void cancellationStopsSequentialReview(){
    Fake f=new Fake();f.cancelAfterFirst=true;ConversationSession s=team(f);
    assertEquals(ConversationSession.Status.CANCELLED,s.run(s.begin("رتب يومي")).status);
    assertEquals(1,f.calls);assertTrue(s.history().isEmpty());
  }
  @Test public void codingRoleReviewerDoesNotGetPrivateNotes(){
    Fake f=new Fake();ConversationSession s=team(f);
    assertTrue(s.setPurpose(ConversationSession.Purpose.PROGRAMMING));
    ConversationSession.Turn r=s.run(s.begin("اكتب دالة Python","SyntheticPrivateNote"));
    assertEquals(ConversationSession.Status.DRAFT,r.status);
    assertTrue(f.review.get(0).text.contains("مراجع برمجي"));
    assertFalse(f.review.stream().anyMatch(x->x.text.contains("SyntheticPrivateNote")));
  }
  @Test public void tooLargeReviewDoesNotFallBackToCandidate(){
    Fake f=new Fake();f.first="س".repeat(2200);ConversationSession s=team(f);
    assertEquals(ConversationSession.Status.INCOMPLETE,s.run(s.begin("س".repeat(1200))).status);
    assertEquals(1,f.calls);assertTrue(s.history().isEmpty());
  }
  @Test public void singleModeCallsProviderOnce(){
    Fake f=new Fake();ConversationSession s=new ConversationSession(f);
    ConversationSession.Turn r=s.run(s.begin("رتب يومي"));
    assertEquals(1,f.calls);assertEquals(ConversationSession.Status.DRAFT,r.status);
    assertFalse(r.twoRoleDraft);
  }
}