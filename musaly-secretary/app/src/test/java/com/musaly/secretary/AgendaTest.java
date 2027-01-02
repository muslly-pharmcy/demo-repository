package com.musaly.secretary;

import org.junit.Test;
import static org.junit.Assert.*;
import java.time.*;
import java.util.*;

public class AgendaTest {
    @Test public void androidXmlIndentationIsNotAnAgendaRow() {
        String data=Agenda.encode(Agenda.read(null,"مهمة: legacy\nمسودة دين: synthetic"));
        assertFalse(data.endsWith("\n"));
        assertEquals(data,Agenda.encode(Agenda.read(data+"\n    ","")));
        assertTrue(Agenda.read("    ","").isEmpty());
    }

    @Test public void migration() {
        List<Draft> rows=Agenda.read(null,"مسودة دين: x\tس\nمنجزة: غداً\nمهمة: x\n");
        assertNull(rows.get(1).completed);
        assertNull(rows.get(1).due);
        assertNotEquals(rows.get(0).id,rows.get(2).id);
        rows.get(0).recorded=true;
        rows.get(2).urgent=true;
        List<Draft> loaded=Agenda.read(Agenda.encode(rows),"");
        assertEquals(rows.get(0).id,loaded.get(0).id);
        assertEquals("x\tس",loaded.get(0).text);
        assertFalse(loaded.get(0).done);
        assertTrue(loaded.get(0).recorded);
        assertTrue(loaded.get(2).urgent);
        assertTrue(Agenda.read("","مهمة: old").isEmpty());
    }

    @Test public void datesAndOverlap() {
        assertNull(Agenda.parse(""));
        assertThrows(DateTimeException.class,()->Agenda.parse("2027-02-29 23:10"));
        Draft d=new Draft(false,"item",false), other=new Draft(false,"next",false);
        d.due=Agenda.parse("2027-02-28 23:30");
        d.duration=60;
        assertEquals(Instant.parse("2027-02-28T20:30:00Z"),d.due);
        assertTrue(Agenda.conflict(List.of(d),other,Agenda.parse("2027-03-01 00:29"),10));
        assertFalse(Agenda.conflict(List.of(d),other,Agenda.parse("2027-03-01 00:30"),10));
        assertFalse(Agenda.conflict(List.of(d),d,d.due,10));
    }

    @Test public void dailyCountsUseOnlyConfirmedTimesAndNoRowText() {
        List<Draft> rows=Agenda.read(null,"مسودة دين: secret\nمنجزة: unknown\nمهمة: now\nمهمة: tomorrow\nمنجزة: done");
        Instant now=Agenda.parse("2027-01-01 21:00");
        rows.get(2).due=now.minusSeconds(60);
        rows.get(3).due=now.plusSeconds(10800);
        rows.get(4).completed=now;
        rows=Agenda.read(Agenda.encode(rows),"");
        assertEquals("المفتوح 2 • مواعيد اليوم 1 • المتأخر 1 • مسودات للمراجعة 1",Agenda.digest(rows,0,now));
        assertEquals("المتأخر 1 • أُنجز اليوم 1",Agenda.digest(rows,1,now));
        assertEquals("أُنجز اليوم 1 • المتبقي 2 • مواعيد الغد 1",Agenda.digest(rows,2,now));
        rows.get(0).recorded=true;
        assertTrue(Agenda.digest(rows,0,now).endsWith(" 0"));
    }
}
