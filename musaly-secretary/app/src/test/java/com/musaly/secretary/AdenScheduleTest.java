package com.musaly.secretary;

import static org.junit.Assert.*;
import java.time.Instant;
import java.time.LocalTime;
import java.util.TimeZone;
import org.junit.Test;

public class AdenScheduleTest {
    private static final Instant FIRST = Instant.parse("2026-12-31T10:30:00Z");
    private static final Instant SECOND = Instant.parse("2026-12-31T14:00:00Z");
    private static final Instant THIRD = Instant.parse("2026-12-31T18:00:00Z");

    @Test public void allThreeAdenSlots() {
        assertEquals(3, AdenSchedule.TIMES.size());
        assertEquals("Asia/Aden", AdenSchedule.ZONE.getId());
        assertEquals(FIRST, AdenSchedule.next(FIRST.minusMillis(1), AdenSchedule.TIMES.get(0)));
        assertEquals(SECOND, AdenSchedule.next(FIRST, AdenSchedule.TIMES.get(1)));
        assertEquals(THIRD, AdenSchedule.next(SECOND, AdenSchedule.TIMES.get(2)));
    }

    @Test public void deviceZoneDoesNotShiftAdenTime() {
        TimeZone old = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"));
            assertEquals(FIRST, AdenSchedule.next(FIRST.minusSeconds(30), AdenSchedule.TIMES.get(0)));
        } finally { TimeZone.setDefault(old); }
    }

    @Test public void exactBoundaryAdvancesToNextDay() {
        for (LocalTime slot : AdenSchedule.TIMES) {
            Instant at = AdenSchedule.next(FIRST.minusSeconds(1), slot);
            assertEquals(at.plusSeconds(86400), AdenSchedule.next(at, slot));
        }
    }

    @Test public void lateDeliveryDoesNotShiftSchedule() {
        assertEquals(Instant.parse("2027-01-01T18:00:00Z"),
                AdenSchedule.next(THIRD.plusSeconds(1200), AdenSchedule.TIMES.get(2)));
    }

    @Test public void leapDay() {
        assertEquals(Instant.parse("2028-02-29T10:30:00Z"), AdenSchedule.next(
                Instant.parse("2028-02-28T20:59:59Z"), AdenSchedule.TIMES.get(0)));
    }

    @Test public void acceptsEachDelivery() {
        assertTrue(AdenSchedule.due(0, FIRST, FIRST, 0));
        assertTrue(AdenSchedule.due(1, SECOND, SECOND.plusSeconds(600), 0));
        assertTrue(AdenSchedule.due(2, THIRD, THIRD, 0));
    }

    @Test public void rejectsDuplicateButAllowsTomorrow() {
        assertFalse(AdenSchedule.due(0, FIRST, FIRST, FIRST.toEpochMilli()));
        Instant tomorrow = FIRST.plusSeconds(86400);
        assertTrue(AdenSchedule.due(0, tomorrow, tomorrow, FIRST.toEpochMilli()));
    }

    @Test public void rejectsStaleNotifications() {
        assertFalse(AdenSchedule.due(0, FIRST, SECOND, 0));
        assertFalse(AdenSchedule.due(1, SECOND, THIRD, 0));
        assertFalse(AdenSchedule.due(2, THIRD, THIRD.plusSeconds(10800), 0));
    }

    @Test public void rejectsEarlyOrInvalidAlarm() {
        assertFalse(AdenSchedule.due(0, FIRST, FIRST.minusMillis(1), 0));
        assertFalse(AdenSchedule.due(0, SECOND, SECOND, 0));
        assertFalse(AdenSchedule.due(-1, THIRD, THIRD, 0));
        assertFalse(AdenSchedule.due(3, THIRD, THIRD, 0));
    }
}
