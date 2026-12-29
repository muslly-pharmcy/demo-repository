package com.musaly.secretary;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;
public class ManualPlanInputTest {
 private void rejects(Runnable action){try{action.run();fail("Expected invalid input");}catch(IllegalArgumentException expected){}}
 private ManualPlanInput.Entry task(String id,String title,String minutes,ManualPlanInput.Priority priority,boolean required){return new ManualPlanInput.Entry(id,title,minutes,priority,required);}
 @Test public void localizedNumbers(){assertEquals(12,ManualPlanInput.duration("١٢"));assertEquals(12,ManualPlanInput.duration("۱۲"));assertEquals(570,ManualPlanInput.minute("٠٩:٣٠",false));assertEquals(1440,ManualPlanInput.minute("24:00",true));assertEquals("09:30",ManualPlanInput.time(570));}
 @Test public void invalidInputs(){rejects(()->ManualPlanInput.minute("24:00",false));rejects(()->ManualPlanInput.minute("09:60",true));rejects(()->ManualPlanInput.duration("-1"));rejects(()->ManualPlanInput.duration("0"));rejects(()->ManualPlanInput.duration("1441"));rejects(()->task("a"," ","5",ManualPlanInput.Priority.NORMAL,false));}
 @Test public void priorityAndDuration(){var high=task("h","مراجعة","40",ManualPlanInput.Priority.HIGH,true);var normal=task("n","ترتيب","30",ManualPlanInput.Priority.NORMAL,false);var p=ManualPlanInput.propose(Arrays.asList(normal,high),"09:00","10:00");assertEquals(ConstraintPlanner.State.DRAFT,p.state);assertTrue(p.requiresUserReview);assertEquals(1,p.slots.size());assertEquals("h",p.slots.get(0).taskId);assertEquals(540,p.slots.get(0).start);assertEquals(580,p.slots.get(0).end);assertEquals("n",p.deferred.get(0).taskId);}
 @Test public void requiredDeferredAndDuplicate(){var unavailable=task("a","مراجعة","90",ManualPlanInput.Priority.HIGH,true);assertEquals(ConstraintPlanner.State.DRAFT_REQUIRED_UNPLACED,ManualPlanInput.propose(Collections.singletonList(unavailable),"09:00","10:00").state);var duplicate=task("b","مراجعة","20",ManualPlanInput.Priority.NORMAL,false);assertEquals(ConstraintPlanner.State.CLARIFY,ManualPlanInput.propose(Arrays.asList(unavailable,duplicate),"09:00","11:00").state);rejects(()->ManualPlanInput.propose(Collections.emptyList(),"09:00","10:00"));rejects(()->ManualPlanInput.propose(Collections.singletonList(duplicate),"10:00","09:00"));}
}
