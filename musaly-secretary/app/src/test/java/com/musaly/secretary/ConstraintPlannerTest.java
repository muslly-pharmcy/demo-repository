package com.musaly.secretary;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;

public class ConstraintPlannerTest {
    private static ConstraintPlanner.Task t(String id,int minutes,int priority,boolean required){
        return new ConstraintPlanner.Task(id,id,"self",id,minutes,priority,0,required,null);
    }
    private static ConstraintPlanner.Window w(int start,int end){return new ConstraintPlanner.Window("self",start,end);}
    private static ConstraintPlanner.Plan p(List<ConstraintPlanner.Task> ts,int end){
        return ConstraintPlanner.propose(ts,Arrays.asList(w(0,end)));
    }
    @Test public void exactFirstDeadline55Not90(){
        List<ConstraintPlanner.Task> tasks=Arrays.asList(t("files",20,4,false),t("list",15,3,false),t("papers",10,2,false),t("break",10,1,true));
        ConstraintPlanner.Plan result=p(tasks,60);
        assertEquals(ConstraintPlanner.State.DRAFT,result.state);
        assertEquals(55,result.personMinutes);assertEquals(55,result.elapsedMinutes);
        assertEquals(4,result.slots.size());assertTrue(result.deferred.isEmpty());
        assertTrue(result.requiresUserReview);assertTrue(ConstraintPlanner.valid(tasks,Arrays.asList(w(0,60)),result));
    }
    @Test public void amended30NoShortenedOrInventedTasks(){
        List<ConstraintPlanner.Task> tasks=Arrays.asList(t("files",20,4,false),t("list",15,100,true),t("papers",10,2,false),t("break",10,90,true));
        ConstraintPlanner.Plan result=p(tasks,30);
        assertEquals(25,result.personMinutes);assertEquals(2,result.slots.size());assertEquals(2,result.deferred.size());
        assertEquals("list",result.slots.get(0).taskId);assertEquals(15,result.slots.get(0).end);
        assertEquals("break",result.slots.get(1).taskId);assertEquals(10,result.slots.get(1).end-result.slots.get(1).start);
        assertTrue(ConstraintPlanner.valid(tasks,Arrays.asList(w(0,30)),result));
    }
    @Test public void ambiguityNoFictitiousDurationsOrTasks(){
        assertEquals(ConstraintPlanner.State.CLARIFY,p(Collections.emptyList(),20).state);
        ConstraintPlanner.Task unknown=new ConstraintPlanner.Task("shelves","ترتيب الرف","worker1","sort:A",null,1,0,false,null);
        ConstraintPlanner.Plan result=ConstraintPlanner.propose(Arrays.asList(unknown),Arrays.asList(new ConstraintPlanner.Window("worker1",0,30)));
        assertEquals(ConstraintPlanner.State.CLARIFY,result.state);assertTrue(result.slots.isEmpty());
        assertTrue(result.clarification.contains("مدة"));
    }
    @Test public void followupPriorityBagFiveThenPapers15(){
        ConstraintPlanner.Plan result=p(Arrays.asList(t("papers",15,2,false),t("shopping",10,1,false),t("bag",5,100,true)),20);
        assertEquals(20,result.personMinutes);assertEquals("bag",result.slots.get(0).taskId);
        assertEquals("papers",result.slots.get(1).taskId);assertEquals("shopping",result.deferred.get(0).taskId);
    }
    @Test public void delayedTeamConfirmedSyntheticDurationsNotOriginalModelGuesses(){
        // These numbers are explicit hypothetical confirmation for this algorithm test,
        // not facts inferred from the original ambiguous model benchmark.
        List<ConstraintPlanner.Task> ts=Arrays.asList(
           new ConstraintPlanner.Task("sort","ترتيب A","w1","sort:A",25,2,0,false,null),
           new ConstraintPlanner.Task("count","تسجيل B","w2","count:B",20,1,0,false,null));
        ConstraintPlanner.Plan result=ConstraintPlanner.propose(ts,Arrays.asList(new ConstraintPlanner.Window("w1",0,30),new ConstraintPlanner.Window("w2",10,30)));
        assertEquals(45,result.personMinutes); assertEquals(30,result.elapsedMinutes);
        assertEquals(10,result.slots.get(1).start);assertEquals(30,result.slots.get(1).end);
        // 21-minute confirmed scope cannot fit the delayed worker's 20-minute availability.
        ts=Arrays.asList(ts.get(0),new ConstraintPlanner.Task("count","تسجيل B","w2","count:B",21,1,0,false,null));
        result=ConstraintPlanner.propose(ts,Arrays.asList(new ConstraintPlanner.Window("w1",0,30),new ConstraintPlanner.Window("w2",10,30)));
        assertEquals(25,result.personMinutes);assertEquals("count",result.deferred.get(0).taskId);
    }
    @Test public void duplicateWorkKeyClarifies(){
        List<ConstraintPlanner.Task> ts=Arrays.asList(
            new ConstraintPlanner.Task("a","count","w1","count:SHELF-A",10,1,0,false,null),
            new ConstraintPlanner.Task("b","count","w2","count:SHELF-A",10,1,0,false,null));
        assertEquals(ConstraintPlanner.State.CLARIFY,ConstraintPlanner.propose(ts,Arrays.asList(new ConstraintPlanner.Window("w1",0,30),new ConstraintPlanner.Window("w2",0,30))).state);
    }
    @Test public void prerequisiteHandoffAndDeferred(){
        List<ConstraintPlanner.Task> ts=Arrays.asList(
           new ConstraintPlanner.Task("count","count","w2","count:A",10,100,0,true,"sort"),
           new ConstraintPlanner.Task("sort","sort","w1","sort:A",15,1,0,false,null));
        List<ConstraintPlanner.Window> windows=Arrays.asList(new ConstraintPlanner.Window("w1",0,30),new ConstraintPlanner.Window("w2",10,30));
        ConstraintPlanner.Plan result=ConstraintPlanner.propose(ts,windows);
        assertEquals("sort",result.slots.get(0).taskId);assertEquals(15,result.slots.get(1).start);
        assertEquals(25,result.elapsedMinutes);assertTrue(ConstraintPlanner.valid(ts,windows,result));
        windows=Arrays.asList(new ConstraintPlanner.Window("w1",0,10),new ConstraintPlanner.Window("w2",10,30));
        result=ConstraintPlanner.propose(ts,windows);
        assertEquals(ConstraintPlanner.State.DRAFT_REQUIRED_UNPLACED,result.state);
        assertEquals(ConstraintPlanner.Why.PREREQUISITE_DEFERRED,result.deferred.get(1).reason);
    }
    @Test public void noCrossWindowSplitting(){
        List<ConstraintPlanner.Task> tasks=Arrays.asList(t("a",20,1,true));
        ConstraintPlanner.Plan result=ConstraintPlanner.propose(tasks,Arrays.asList(w(0,15),w(20,35)));
        assertEquals(ConstraintPlanner.State.DRAFT_REQUIRED_UNPLACED,result.state);
        assertTrue(result.slots.isEmpty());assertEquals(0,result.personMinutes);
    }
    @Test public void rejectsOverlappingWindowsCyclesAndInvalidMinutes(){
        assertEquals(ConstraintPlanner.State.CLARIFY,ConstraintPlanner.propose(Arrays.asList(t("a",5,1,false)),Arrays.asList(w(0,20),w(10,30))).state);
        assertEquals(ConstraintPlanner.State.CLARIFY,p(Arrays.asList(t("a",0,1,false)),20).state);
        List<ConstraintPlanner.Task> ts=Arrays.asList(new ConstraintPlanner.Task("a","a","self","a",5,1,0,false,"b"),new ConstraintPlanner.Task("b","b","self","b",5,1,0,false,"a"));
        assertEquals(ConstraintPlanner.State.CLARIFY,p(ts,20).state);
    }
    @Test public void requiredPrerequisiteInheritsBeforeHighOptional(){
        List<ConstraintPlanner.Task> ts=Arrays.asList(
            t("optional",10,100,false),
            new ConstraintPlanner.Task("required","required","self","required",10,20,0,true,"prep"),
            t("prep",10,0,false));
        ConstraintPlanner.Plan result=p(ts,20);
        assertEquals(ConstraintPlanner.State.DRAFT,result.state);
        assertEquals("prep",result.slots.get(0).taskId);
        assertEquals("required",result.slots.get(1).taskId);
        assertEquals("optional",result.deferred.get(0).taskId);
        assertEquals(20,result.personMinutes);
        assertTrue(ConstraintPlanner.valid(ts,Arrays.asList(w(0,20)),result));
    }
    @Test public void transitiveInheritanceAcrossWorkersAndDelayedWindow(){
        List<ConstraintPlanner.Task> ts=Arrays.asList(
            new ConstraintPlanner.Task("optional","optional","w1","optional",10,100,0,false,null),
            new ConstraintPlanner.Task("finish","finish","w2","finish",5,30,0,true,"handoff"),
            new ConstraintPlanner.Task("handoff","handoff","w1","handoff",5,0,0,false,"prep"),
            new ConstraintPlanner.Task("prep","prep","w1","prep",5,0,0,false,null));
        List<ConstraintPlanner.Window> ws=Arrays.asList(new ConstraintPlanner.Window("w1",0,10),
                new ConstraintPlanner.Window("w2",12,17));
        ConstraintPlanner.Plan result=ConstraintPlanner.propose(ts,ws);
        assertEquals(ConstraintPlanner.State.DRAFT,result.state);
        assertEquals("prep",result.slots.get(0).taskId);
        assertEquals("handoff",result.slots.get(1).taskId);
        assertEquals("finish",result.slots.get(2).taskId);
        assertEquals(12,result.slots.get(2).start);
        assertEquals(17,result.slots.get(2).end);
        assertEquals("optional",result.deferred.get(0).taskId);
        assertTrue(ConstraintPlanner.valid(ts,ws,result));
    }
    @Test public void inheritedOptionalPriorityCannotDisplaceRequiredDemand(){
        List<ConstraintPlanner.Task> ts=Arrays.asList(
            new ConstraintPlanner.Task("optional","optional","self","optional",5,100,0,false,"prep"),
            t("prep",10,0,false),t("required",15,0,true));
        ConstraintPlanner.Plan result=p(ts,15);
        assertEquals(ConstraintPlanner.State.DRAFT,result.state);
        assertEquals(1,result.slots.size());
        assertEquals("required",result.slots.get(0).taskId);
        assertEquals(15,result.personMinutes);
        assertEquals(2,result.deferred.size());
    }
    @Test public void seededDependencyCalendarCases(){
        Random random=new Random(42126);
        for(int i=0;i<1000;i++){
            List<ConstraintPlanner.Task> tasks=new ArrayList<>();
            for(int j=0;j<12;j++){
                String pre=j>0&&random.nextBoolean()?"task"+random.nextInt(j):null;
                tasks.add(new ConstraintPlanner.Task("task"+j,"task"+j,"w"+random.nextInt(2),
                    "scope"+j,1+random.nextInt(25),random.nextInt(101),random.nextInt(25),
                    random.nextBoolean(),pre));
            }
            List<ConstraintPlanner.Window> windows=Arrays.asList(new ConstraintPlanner.Window("w0",0,25),
                    new ConstraintPlanner.Window("w0",35,60),new ConstraintPlanner.Window("w1",10,50));
            ConstraintPlanner.Plan result=ConstraintPlanner.propose(tasks,windows);
            assertTrue(ConstraintPlanner.valid(tasks,windows,result));
            assertEquals(12,result.slots.size()+result.deferred.size());
            assertTrue(result.personMinutes<=90);
        }
    }
    @Test public void seededInvariantCases(){
        Random random=new Random(42026);
        for(int i=0;i<1000;i++){
            List<ConstraintPlanner.Task> tasks=new ArrayList<>();
            for(int j=0;j<10;j++)tasks.add(t("task"+j,1+random.nextInt(30),random.nextInt(100),random.nextBoolean()));
            List<ConstraintPlanner.Window> windows=Arrays.asList(w(0,20+random.nextInt(100)));
            ConstraintPlanner.Plan result=ConstraintPlanner.propose(tasks,windows);
            assertTrue(ConstraintPlanner.valid(tasks,windows,result));
            assertEquals(10,result.slots.size()+result.deferred.size());
            assertTrue(result.personMinutes<=windows.get(0).end);
        }
    }
}
