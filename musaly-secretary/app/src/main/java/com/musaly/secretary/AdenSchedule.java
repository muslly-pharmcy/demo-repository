package com.musaly.secretary;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

final class AdenSchedule {
    static final ZoneId ZONE = ZoneId.of("Asia/Aden");
    static final List<LocalTime> TIMES = Collections.unmodifiableList(Arrays.asList(
            LocalTime.of(13, 30), LocalTime.of(17, 0), LocalTime.of(21, 0)));

    static Instant next(Instant now, LocalTime slot) {
        ZonedDateTime today = now.atZone(ZONE).with(slot);
        return (today.toInstant().isAfter(now) ? today : today.plusDays(1)).toInstant();
    }

    static boolean due(int id, Instant scheduled, Instant now, long lastSent) {
        if (id < 0 || id >= TIMES.size() || scheduled.isAfter(now)
                || scheduled.toEpochMilli() <= lastSent) return false;
        ZonedDateTime local = scheduled.atZone(ZONE);
        return local.toLocalTime().equals(TIMES.get(id))
                && local.toLocalDate().equals(now.atZone(ZONE).toLocalDate())
                && (id == TIMES.size() - 1 || now.atZone(ZONE).toLocalTime().isBefore(TIMES.get(id + 1)));
    }

    private AdenSchedule() {}
}
