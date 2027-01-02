package com.musaly.secretary;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.*;

/** Versioned local rows. Legacy entries have no implicit creation or completion dates. */
final class Agenda {
    static final String STORE = "musaly_agenda";
    static final String KEY = "agendaV2";
    static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm",Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT).withZone(AdenSchedule.ZONE);

    static Instant parse(String value) {
        return value.trim().isEmpty() ? null : LocalDateTime.parse(value.trim(),FORMAT)
                .atZone(AdenSchedule.ZONE).toInstant();
    }

    private static String pack(String s){
        return Base64.getEncoder().encodeToString(s.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    private static String unpack(String s){
        return new String(Base64.getDecoder().decode(s),java.nio.charset.StandardCharsets.UTF_8);
    }

    static String encode(List<Draft> rows) {
        StringBuilder out = new StringBuilder();
        for (Draft d : rows) {
            if (out.length()!=0) out.append('\n');
            out.append("v3:").append(pack(d.worker)).append(':').append(pack(d.project)).append(':').append(d.id).append('\t').append(d.recorded).append('\t').append(d.urgent)
                .append('\t').append(d.due == null ? "" : d.due)
                .append('\t').append(d.completed == null ? "" : d.completed)
                .append('\t').append(d.duration).append('\t').append(d.line());
        }
        return out.toString();
    }

    static List<Draft> read(String saved, String legacy) {
        List<Draft> rows = new ArrayList<>();
        for (String row : (saved == null ? legacy : saved).split("\n")) {
            // Android may indent the closing XML tag after a trailing newline.
            if (row.trim().isEmpty()) continue;
            if (saved == null) { rows.add(Draft.fromLine(row)); continue; }
            String[] f = row.split("\t",7);
            Draft d = Draft.fromLine(f[6]);
            if(f[0].startsWith("v3:")){
                String[] header=f[0].split(":",4);
                d.worker=unpack(header[1]);
                d.project=unpack(header[2]);
                f[0]=header[3];
            }
            d.id = UUID.fromString(f[0]).toString();
            d.recorded = d.debt && Boolean.parseBoolean(f[1]);
            d.urgent = Boolean.parseBoolean(f[2]);
            d.due = f[3].isEmpty() ? null : Instant.parse(f[3]);
            d.completed = f[4].isEmpty() ? null : Instant.parse(f[4]);
            d.duration = Integer.parseInt(f[5]);
            rows.add(d);
        }
        return rows;
    }

    static boolean conflict(List<Draft> rows, Draft self, Instant start, int minutes) {
        if (start == null || minutes == 0 || self.done) return false;
        for (Draft d : rows) {
            if (d == self || !d.worker.equals(self.worker) || d.done || d.due == null || d.duration == 0) continue;
            if (start.isBefore(d.due.plusSeconds(60L*d.duration))
                    && d.due.isBefore(start.plusSeconds(60L*minutes))) return true;
        }
        return false;
    }

    static List<Draft> review(List<Draft> rows,int slot,Instant now){
        LocalDate today=now.atZone(AdenSchedule.ZONE).toLocalDate();
        List<Draft> result=new ArrayList<>();
        for(Draft d:rows){
            if(d.debt){if(slot==0&&!d.recorded)result.add(d);continue;}
            if(d.done){
                if(slot==1&&d.completed!=null&&d.completed.atZone(AdenSchedule.ZONE).toLocalDate().equals(today))
                    result.add(d);
                continue;
            }
            LocalDate due=d.due==null?null:d.due.atZone(AdenSchedule.ZONE).toLocalDate();
            if(slot==0&&(due==null||!due.isAfter(today)) ||
               slot==1&&due!=null&&d.due.plusSeconds(d.duration*60L).isBefore(now) ||
               slot==2&&(due==null||!due.isAfter(today)))result.add(d);
        }
        return result;
    }

    static String digest(List<Draft> rows, int slot, Instant now) {
        LocalDate today = now.atZone(AdenSchedule.ZONE).toLocalDate();
        int open=0, due=0, late=0, debts=0, finished=0, tomorrow=0;
        for (Draft d : rows) {
            if (d.debt) { if (!d.recorded) debts++; continue; }
            if (d.done) {
                if (d.completed != null && d.completed.atZone(AdenSchedule.ZONE).toLocalDate().equals(today)) finished++;
                continue;
            }
            open++;
            if (d.due == null) continue;
            LocalDate day = d.due.atZone(AdenSchedule.ZONE).toLocalDate();
            if (day.equals(today)) due++;
            if (day.equals(today.plusDays(1))) tomorrow++;
            if (d.due.plusSeconds(d.duration*60L).isBefore(now)) late++;
        }
        switch (slot) {
            case 0: return "المفتوح "+open+" • مواعيد اليوم "+due+" • المتأخر "+late+" • مسودات للمراجعة "+debts;
            case 1: return "المتأخر "+late+" • أُنجز اليوم "+finished;
            case 2: return "أُنجز اليوم "+finished+" • المتبقي "+open+" • مواعيد الغد "+tomorrow;
            default: throw new IllegalArgumentException();
        }
    }
}

