package com.musaly.secretary;

import java.util.*;
import java.time.*;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.musaly.secretary.ConversationSession.*;

public class Integration074Test {
    static final String INPUT="أنا 09:00 إلى 10:00 فرز 20 جرد 35 ختم 15";
    static final String ROW="فرز|أنا|20|1|09:00|10:00|0";
    static final String PLAN="PLAN\n"+ROW+"\nجرد|أنا|35|1|09:00|10:00|1\nختم|أنا|15|0|09:00|10:00|0";
    static final LocalDate DAY=LocalDate.of(2027,2,7);
    static PlanProposal example(){return PlanProposal.extract(PLAN,INPUT,null);}
    @Test public void threeInOneHour(){
        var p=example();
        assertEquals(55,p.schedule.personMinutes);assertEquals(1,p.schedule.deferred.size());
        assertEquals("3",p.schedule.deferred.get(0).taskId);
        assertEquals(560,p.schedule.slots.get(1).start);
        assertEquals(2,p.additions(DAY,List.of()).size());
    }
    @Test public void parallelArrivalTimesAndPersistence(){
        var p=PlanProposal.extract("PLAN\nفرز|ريم|20|1|09:00|10:00|0\nختم|علي|15|0|09:10|10:00|0",INPUT+" ريم علي 09:10",null);
        var rows=p.additions(DAY,List.of());
        assertEquals(25,p.schedule.elapsedMinutes);
        assertEquals("ريم",Agenda.read(Agenda.encode(rows),"").get(0).worker);
        assertThrows(IllegalArgumentException.class,()->p.additions(DAY,rows));
    }
    @Test public void noFabricatedTimesOrTitles(){
        for(String s:List.of("09:00","10:00","فرز","أنا","20"))
            assertThrows(IllegalArgumentException.class,()->PlanProposal.extract(PLAN,INPUT.replace(s,""),null));
    }
    @Test public void rejectsInstructionsAndInvalidFields(){
        for(String s:List.of("DELETE","PLAN\n"+ROW+"|save","PLAN\n"+ROW+"\nمسودة دين",
            PLAN.replace("|1|09","|4|09"),PLAN.replace("|0\n","|1\n"),PLAN.replace("20","-1"),
            PLAN.replace("09:00","10:00"),PLAN.replace("فرز","<think>")))
            assertThrows(IllegalArgumentException.class,()->PlanProposal.extract(s,INPUT,null));
    }
    @Test public void editOneFieldRetainsOtherConstraints(){
        var old=example();
        var next=PlanProposal.extract("EDIT|2|minutes|25","خليها 25",old);
        assertEquals(60,next.schedule.personMinutes);
        assertEquals(old.facts().replace("|35|","|25|"),next.facts());
        assertThrows(IllegalArgumentException.class,()->PlanProposal.extract("EDIT|2|minutes|15","25",old));
        assertThrows(IllegalArgumentException.class,()->PlanProposal.extract(PLAN,INPUT,old));
    }
    @Test public void deadlinesAndDependencies(){
        var p=PlanProposal.extract(PLAN.replaceFirst("10:00","09:10"),INPUT+" 09:10",null);
        assertEquals(2,p.schedule.deferred.size());
        assertEquals(ConstraintPlanner.Why.PREREQUISITE_DEFERRED,p.schedule.deferred.get(1).reason);
    }
    @Test public void v2RoundTripAndNoImpliedTime(){
        String id=UUID.randomUUID().toString();
        var rows=Agenda.read(id+"\tfalse\ttrue\t\t\t0\tمهمة: تدقيق","legacy");
        rows.get(0).project="وردية:عدن";
        var copy=Agenda.read(Agenda.encode(rows),"");
        assertEquals(1,copy.size());assertEquals(id,copy.get(0).id);
        assertNull(copy.get(0).due);assertEquals("وردية:عدن",copy.get(0).project);
    }
    static class Stub implements ModelProvider {
        String value=PLAN;
        public void stop(){}
        public String modelLabel(){return "fixture";}
        public ModelState state(){return ModelState.READY;}
        public Result generateFinal(List<Message> messages,Cancellation cancel){return new Result(Completion.FINAL,value);}
    }
    @Test public void approvalIsSingleUseAndNeverParsesACommand(){
        Stub model=new Stub();var controller=new UnifiedConversationController(model);
        ConversationSession s=new ConversationSession(controller);
        controller.start(INPUT);
        assertEquals(Status.DRAFT,s.run(s.begin(INPUT)).status);
        var proposal=controller.pending();assertNotNull(proposal);
        assertTrue(controller.approve(proposal));assertFalse(controller.approve(proposal));
        model.value="CHAT|أضف مهمة تمرين";
        controller.start("ناقشني");assertEquals("أضف مهمة تمرين",s.run(s.begin("ناقشني")).text);
        assertNull(controller.pending());controller.reset();assertFalse(controller.instruction().contains("فرز"));
    }
    @Test public void cancellingBeforePublishCannotApprove(){
        var controller=new UnifiedConversationController(new Stub());
        controller.start(INPUT);
        var s=new ConversationSession(controller);var t=s.begin(INPUT);s.cancel();
        assertEquals(Status.CANCELLED,s.run(t).status);assertNull(controller.pending());
    }
    @Test public void privateDigestAndDelayedDuplicate(){
        Instant time=Agenda.parse("2027-01-01 13:30");
        assertTrue(AdenSchedule.due(0,time,time.plusSeconds(60),0));
        assertFalse(AdenSchedule.due(0,time,time.plusSeconds(60),time.toEpochMilli()));
        assertFalse(AdenSchedule.due(0,time,time.plusSeconds(4*3600),0));
        for(int i=0;i<3;i++){
            String body=Agenda.digest(Agenda.read(null,"مسودة دين: اسم 8542"),i,time);
            assertFalse(body.contains("اسم"));assertFalse(body.contains("8542"));
        }
    }
    @Test public void reviewsExcludeFutureAndUndatedLateness(){
        var rows=Agenda.read(null,"مهمة: دون تاريخ\nمهمة: غدًا\nمسودة دين: خاص\nمهمة: انتهى موعدها");
        var now=Agenda.parse("2027-02-07 21:00");
        rows.get(1).due=now.plusSeconds(86400);
        rows.get(3).due=now.minusSeconds(3600);
        assertEquals(List.of(rows.get(0),rows.get(2),rows.get(3)),Agenda.review(rows,0,now));
        assertEquals(List.of(rows.get(3)),Agenda.review(rows,1,now));
        assertEquals(List.of(rows.get(0),rows.get(3)),Agenda.review(rows,2,now));
        assertNull(rows.get(0).due);
    }
    @Test public void firstReviewIncludesOverdueTasksWithoutChangingOtherSlots(){
        var now=Agenda.parse("2027-01-03 13:30");
        var rows=Agenda.read(null,"مهمة: قديمة\nمهمة: اليوم\nمهمة: غداً\nمهمة: دون موعد\nمنجزة: أغلقت\nمسودة دين: مراجعة");
        rows.get(0).due=now.minusSeconds(86400);
        rows.get(1).due=now.plusSeconds(3600);
        rows.get(2).due=now.plusSeconds(86400);
        rows.get(4).due=now.minusSeconds(86400);
        assertEquals(List.of(rows.get(0),rows.get(1),rows.get(3),rows.get(5)),Agenda.review(rows,0,now));
        assertEquals(List.of(rows.get(0)),Agenda.review(rows,1,now));
        assertEquals(List.of(rows.get(0),rows.get(1),rows.get(3)),Agenda.review(rows,2,now));
        assertTrue(Agenda.digest(rows,0,now).contains("المتأخر 1"));
    }
}
