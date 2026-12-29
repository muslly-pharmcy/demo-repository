package com.musaly.secretary;
import java.util.*;
public final class IntegrationTest{
 static int n;static void ok(boolean x){if(!x)throw new AssertionError();n++;}
 static String plan="{\"kind\":\"plan\",\"question\":\"\",\"draft\":\"\",\"window\":60,\"tasks\":[{\"title\":\"جرد\",\"minutes\":20,\"required\":true,\"worker\":\"self\"}],\"workers\":[{\"worker\":\"self\",\"after\":0}]}";
 public static void main(String[]z){
  ok(HybridProposal.parse(plan).isPresent());
  ok(HybridProposal.parse(plan.replace("60","0")).isEmpty());
  ok(HybridProposal.parse(plan.replace("20","1441")).isEmpty());
  ok(HybridProposal.parse(plan.replace("self\",\"after","second\",\"after")).isEmpty());
  ok(HybridProposal.parse(plan.replace("\"question\":\"\",","\"question\":\"\",\"question\":\"\",")).isEmpty());
  ok(HybridProposal.parse(plan.replace("\"plan\"","\"PLAN\"")).isEmpty());
  ok(HybridProposal.parse(plan+"junk").isEmpty());
  ArrayDeque<Runnable> bg=new ArrayDeque<>(),ui=new ArrayDeque<>();
  ConversationSession.LocalModel fake=new ConversationSession.LocalModel(){
   public ConversationSession.ModelState state(){return ConversationSession.ModelState.READY;}
   public ConversationSession.Result generateFinal(List<ConversationSession.Message> p,ConversationSession.Cancellation c){return new ConversationSession.Result(ConversationSession.Completion.FINAL,"مسودة تجريبية");}
  };
  ConversationSession session=new ConversationSession(fake);ConversationUiEpoch bridge=new ConversationUiEpoch(session,bg::add,ui::add);
  List<ConversationSession.Turn> got=new ArrayList<>();
  bridge.send("اختبار",got::add);bg.remove().run();bridge.clear();ui.remove().run();ok(got.isEmpty());
  bridge.send("اختبار",got::add);bg.remove().run();ui.remove().run();ok(got.size()==1&&got.get(0).status==ConversationSession.Status.DRAFT);
  bridge.send("اختبار",got::add);bridge.cancel();bg.remove().run();ui.remove().run();ok(got.size()==1);
  bridge.close();bridge.send("اختبار",got::add);ok(bg.isEmpty());
  HybridProposalRoute disabled=new HybridProposalRoute(new HybridProposalRoute.Extractor(){
      public boolean qualified(){return true;}
      public HybridProposalRoute.Request begin(String s){throw new AssertionError("must not activate");}
  },Runnable::run);
  List<HybridProposalRoute.Result> h=new ArrayList<>();
  disabled.request("اختبار",h::add);
  ok(h.size()==1&&h.get(0).status==HybridProposalRoute.Status.NOT_QUALIFIED);
  System.out.println(n+" integration/parser fake checks passed");
 }
}
