package com.musaly.secretary;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;

public class ConfirmedPlanningContextTest {
    private static ManualPlanInput.Entry task(String id,String minutes){
        return new ManualPlanInput.Entry(id,id,minutes,ManualPlanInput.Priority.NORMAL,false);
    }
    private static List<ManualPlanInput.Entry> rows(){
        return Arrays.asList(task("a","25"),task("b","25"),task("c","25"));
    }
    private static void refused(Runnable action){
        boolean rejected=false;try{action.run();}catch(IllegalArgumentException ex){rejected=true;}assertTrue(rejected);
    }
    @Test public void hourAndThreeTasksConfirmedAsActualFacts(){
        ConfirmedPlanningContext c=new ConfirmedPlanningContext();
        ConfirmedPlanningContext.Review r=c.prepare(rows(),"09:30","10:30","٣");
        assertNull(c.current());assertEquals(60,r.available);assertEquals(3,r.requested);
        assertEquals(75,r.totalMinutes);
        ConfirmedPlanningContext.Confirmed confirmed=c.confirm(r);
        assertEquals(2,confirmed.plan.slots.size());assertEquals(1,confirmed.plan.deferred.size());
        assertEquals(50,confirmed.plan.personMinutes);assertTrue(confirmed.label().contains("60"));
        assertTrue(confirmed.label().contains("75"));assertEquals(confirmed,c.current());
    }
    @Test public void unknownDurationOrMissingTaskNeverAssumed(){
        ConfirmedPlanningContext c=new ConfirmedPlanningContext();
        refused(()->task("unknown",""));
        refused(()->c.prepare(rows().subList(0,2),"09:30","10:30","3"));
        refused(()->c.prepare(rows(),"","10:30","3"));
        refused(()->c.prepare(rows(),"09:30","10:30",""));
        assertNull(c.current());
    }
    @Test public void staleReviewAndCrossSessionCannotBeConfirmed(){
        ConfirmedPlanningContext c=new ConfirmedPlanningContext();
        ConfirmedPlanningContext.Review old=c.prepare(rows(),"09:30","10:30","3");
        ConfirmedPlanningContext.Review update=c.prepare(rows(),"09:30","11:30","3");
        refused(()->c.confirm(old));assertNull(c.current());
        assertEquals(3,c.confirm(update).plan.slots.size());
        c.clear();assertNull(c.current());refused(()->c.confirm(update));
        assertNull(new ConfirmedPlanningContext().current());
    }
    @Test public void sameSnapshotCannotBeConfirmedTwice(){
        ConfirmedPlanningContext c=new ConfirmedPlanningContext();
        ArrayList<ManualPlanInput.Entry> mutable=new ArrayList<>(rows());
        ConfirmedPlanningContext.Review r=c.prepare(mutable,"09:30","10:30","3");
        mutable.clear();
        assertEquals(3,c.confirm(r).review.entries.size());
        refused(()->c.confirm(r));
    }
    @Test public void scopeExistsForClearAndCancelOrInvalidCorrectionRemovesIt(){
        ConfirmedPlanningContext c=new ConfirmedPlanningContext();
        assertFalse(c.hasScope());
        ConfirmedPlanningContext.Review first=c.prepare(rows(),"09:30","10:30","3");
        assertTrue(c.hasScope());c.discard(first);assertFalse(c.hasScope());
        refused(()->c.confirm(first));
        ConfirmedPlanningContext.Review second=c.prepare(rows(),"09:30","10:30","3");
        c.discard(first);assertTrue(c.hasScope());c.confirm(second);
        assertTrue(c.hasScope());
        refused(()->c.prepare(rows(),"09:30","10:30","2"));
        assertFalse(c.hasScope());assertNull(c.current());
    }
    @Test public void invalidExpectedCountProvidesSpecificGuidance(){
        ConfirmedPlanningContext c=new ConfirmedPlanningContext();
        for(String bad:Arrays.asList("x","-1","0","65")){
            boolean rejected=false;
            try{c.prepare(rows(),"09:30","10:30",bad);}
            catch(IllegalArgumentException ex){rejected=true;assertTrue(ex.getMessage().contains("عدد المهام"));}
            assertTrue(rejected);assertFalse(c.hasScope());
        }
    }
}
