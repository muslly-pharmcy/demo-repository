package com.musaly.secretary;

import java.time.Instant;

/** Immutable, validated calendar draft. Does not read/write a calendar. */
final class CalendarDraft {
    final String title;
    final Instant start,end;
    private CalendarDraft(String t,Instant s,Instant e){title=t;start=s;end=e;}
    static CalendarDraft fromTask(Draft d){
        if(d==null||d.debt||d.done||d.due==null||d.duration<1||d.duration>1440)
            throw new IllegalArgumentException("حدّد موعدًا ومدة لمهمة مفتوحة أولًا.");
        String title=d.text==null?"":d.text.trim();
        if(title.isEmpty()||title.length()>200||title.codePoints().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("راجع اسم المهمة؛ الحد الأقصى ٢٠٠ حرف.");
        try {
            Instant end=d.due.plusSeconds(d.duration*60L);
            d.due.toEpochMilli();end.toEpochMilli();
            return new CalendarDraft(title,d.due,end);
        } catch(java.time.DateTimeException|ArithmeticException e){
            throw new IllegalArgumentException("موعد خارج النطاق المدعوم.");
        }
    }
    boolean matches(Draft d){
        try{CalendarDraft current=fromTask(d);return title.equals(current.title)&&start.equals(current.start)&&end.equals(current.end);}
        catch(IllegalArgumentException ex){return false;}
    }
}
