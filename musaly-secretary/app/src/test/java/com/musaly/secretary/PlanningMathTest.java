package com.musaly.secretary;
import org.junit.Test;
import static org.junit.Assert.*;
public class PlanningMathTest {
 @Test public void confirmedFixedAppointment(){PlanningMath.Before a=PlanningMath.beforeAppointment("09:00","15","0");assertEquals(525,a.start);assertEquals(540,a.finish);assertEquals(540,a.appointment);}
 @Test public void fixedAppointmentWithChangedDuration(){PlanningMath.Before a=PlanningMath.beforeAppointment("09:00","20","0");assertEquals(520,a.start);assertEquals(540,a.appointment);}
 @Test public void bufferAndArabicDigits(){PlanningMath.Before a=PlanningMath.beforeAppointment("٠٩:٠٠","٢٠","٥");assertEquals(515,a.start);assertEquals(535,a.finish);}
 @Test public void delayedWorker(){PlanningMath.Parallel p=PlanningMath.parallel("30","25","10","20");assertTrue(p.fits);assertEquals(30,p.elapsed);assertEquals(45,p.personMinutes);assertEquals(10,p.workerStart);assertEquals(30,p.workerEnd);}
 @Test public void timeShortage(){assertFalse(PlanningMath.parallel("29","25","10","20").fits);}
 @Test public void queueDeferred(){PlanningMath.Queue q=PlanningMath.queue("45","20","15","20");assertTrue(q.requiredFits);assertEquals(35,q.requiredMinutes);assertEquals(10,q.free);assertFalse(q.optionalFits);}
 @Test public void invalidValues(){try{PlanningMath.beforeAppointment("00:05","10","0");fail();}catch(IllegalArgumentException expected){}try{PlanningMath.parallel("30","25","-10","20");fail();}catch(IllegalArgumentException expected){}}
}
