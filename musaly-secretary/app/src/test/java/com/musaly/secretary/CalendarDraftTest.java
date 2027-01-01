package com.musaly.secretary;
import org.junit.Test;
import static org.junit.Assert.*;
import java.time.Instant;

public class CalendarDraftTest {
    private Draft task(){
        Draft d=new Draft(false,"موعد اختبار",false);
        d.due=Instant.parse("2027-01-02T06:00:00Z");d.duration=25;
        return d;
    }
    private void reject(Draft d){try{CalendarDraft.fromTask(d);fail("accepted invalid draft");}catch(IllegalArgumentException ok){}}
    @Test public void exactStartEndAndTitle(){
       CalendarDraft c=CalendarDraft.fromTask(task());
       assertEquals("موعد اختبار",c.title);
       assertEquals(Instant.parse("2027-01-02T06:00:00Z"),c.start);
       assertEquals(Instant.parse("2027-01-02T06:25:00Z"),c.end);
       assertEquals("2027-01-02 09:00",Agenda.FORMAT.format(c.start));
    }
    @Test public void rejectsDebtsAndCompleted(){Draft d=task();d.done=true;reject(d);Draft e=new Draft(true,"دين",false);e.due=d.due;e.duration=25;reject(e);}
    @Test public void rejectsMissingDurationAndDate(){Draft d=task();d.duration=0;reject(d);d.duration=1441;reject(d);d.duration=5;d.due=null;reject(d);}
    @Test public void preventsStaleDraft(){Draft d=task();CalendarDraft c=CalendarDraft.fromTask(d);assertTrue(c.matches(d));d.duration=30;assertFalse(c.matches(d));d.duration=25;d.text="changed";assertFalse(c.matches(d));}
    @Test public void invalidTitleRejected(){Draft d=task();d.text="x\tfoo";reject(d);d.text="";reject(d);}
    @Test public void validatesEpochRange(){Draft d=task();d.due=Instant.MAX;reject(d);}
}
