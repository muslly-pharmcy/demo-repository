package com.musaly.secretary;

import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Only the confirmation screen may create or modify a draft. */
final class Assistant {
    enum Action { TASK, DEBT, SUMMARY, READ, NEXT, HELP, UNKNOWN }
    final Action action;
    final String body;

    private Assistant(Action action, String body) {
        this.action = action;
        this.body = body;
    }

    private static final Pattern ADD = Pattern.compile(
            "^(?:(?:اضف|ضيف|سجل|اكتب|اعمل|اعمل لي|سجل لي|ضيف لي) +)?"
            + "(مهمه(?: جديده)?|مسوده(?: دين)?|دين)(?:[ :،]+(.*)|$)");

    static Assistant parse(String input) {
        String raw = Draft.clean(input).replaceAll("\\s+", " ");
        String key = raw.replaceAll("[ً-ْٰـ]", "").replaceAll("[إأآٱ]", "ا")
                .replace('ة', 'ه').replaceAll("[؟?!.،]+$", "").trim();
        if (key.matches("(?:كم|ايش|وش|ما|ما هي|اعرض|وريني|عندي)? ?(?:مهامي|المهام|المهام المفتوحه|باقي علي|عندي اليوم|عندي|باقي|بقي|عندي مهام|مهمه عندي)|ملخص(?: اليوم| مهامي)?|لخص مهامي"))
            return new Assistant(Action.SUMMARY, "");
        if (key.matches("(اقرا|اقرا لي|اقرا لي كل|اسرد|اسمعني) (مهامي|المهام|المهام المفتوحه)"))
            return new Assistant(Action.READ, "");
        if (key.matches("(مت[يى]|ايش|ما هو|كم باقي (علي|على))? ?(التذكير|التنبيه|الموعد)( القادم| الجاي| التالي)?|مت[يى] تذكرني|مواعيد التذكير"))
            return new Assistant(Action.NEXT, "");
        if (key.matches("مساعده|الاوامر|ايش تقدر تعمل|ساعدني|مرحبا|السلام عليكم"))
            return new Assistant(Action.HELP, "");
        Matcher match = ADD.matcher(key);
        if (match.matches()) {
            // Match the normalized prefix but keep the dictated text intact.
            int i = 0, count = match.group(2) == null ? key.length() : match.start(2);
            while (i < raw.length() && count > 0) {
                char c = raw.charAt(i++);
                if (!(c >= 'ً' && c <= 'ْ') && c != 'ٰ' && c != 'ـ') count--;
            }
            String body = match.group(2) == null ? "" : raw.substring(i).trim();
            return new Assistant(match.group(1).startsWith("مهمه") ? Action.TASK : Action.DEBT, body);
        }
        return new Assistant(Action.UNKNOWN, raw);
    }

    static String summary(List<Draft> drafts, boolean read) {
        int open = 0, done = 0, debt = 0;
        StringBuilder items = new StringBuilder();
        for (int i = drafts.size() - 1; i >= 0; i--) {
            Draft d = drafts.get(i);
            if (d.debt) debt++;
            else if (d.done) done++;
            else if (++open <= 5 && read) items.append("\n").append(open).append(". ").append(d.text);
        }
        if (read && open == 0) return "ما عندك مهام مفتوحة الآن.";
        if (read) return (open > 5 ? "أحدث خمس مهام مفتوحة" : "مهامك المفتوحة") + items;
        if (drafts.isEmpty()) return "قائمتك فارغة. قل أضف مهمة ثم اسم المهمة.";
        return "المهام المفتوحة " + open + "، والمنجزة " + done + "، ومسودات الدين " + debt + ".";
    }

    static String next(Instant now) {
        LocalTime local = now.atZone(AdenSchedule.ZONE).toLocalTime();
        for (LocalTime slot : AdenSchedule.TIMES)
            if (slot.isAfter(local)) return "اليوم الساعة " + slot + " بتوقيت عدن";
        return "غدًا الساعة " + AdenSchedule.TIMES.get(0) + " بتوقيت عدن";
    }
}
