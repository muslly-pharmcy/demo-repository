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

    // These commands are deliberately local and deterministic. Only the existing
    // review screen may save a proposed task/debt; free-text requests never execute.
    private static final String VERB = "(?:اضف|ضيف|سجل|اكتب|اعمل|حط|دون|خل|خلي)(?: لي| عندي)?";
    private static final Pattern ADD = Pattern.compile(
            "^(?:" + VERB + " +)?(مهمه(?: جديده)?|مسوده مهمه|مسوده دين|دين(?: جديد)?|الدين|ملاحظه)(?:[ :،]+(.*)|$)");
    private static final Pattern ADD_TO_LIST = Pattern.compile(
            "^(?:" + VERB + " +)(?:في|ضمن|على|ل) +(?:قائمه المهام|قائمتي|المهام|مهامي)(?:[ :،]+(.*)|$)");
    private static final Pattern NOTE = Pattern.compile(
            "^(?:دون|اكتب|سجل)(?: لي)? +(?:ملاحظه|معلومه)(?:[ :،]+(.*)|$)");

    // Map normalized character positions back to the original text; the user
    // sees their original spelling/diacritics and punctuation in the draft.
    private static final class CommandKey {
        final String raw, key;
        final int[] offsets;
        final int start;
        CommandKey(String input) {
            raw = input == null ? "" : Draft.clean(input).replaceAll("\\s+", " ");
            StringBuilder normalized = new StringBuilder();
            offsets = new int[raw.length()];
            for (int i = 0; i < raw.length(); i++) {
                char c = raw.charAt(i);
                if ((c >= 'ً' && c <= 'ْ') || c == 'ٰ' || c == 'ـ') continue;
                if ("إأآٱ".indexOf(c) >= 0) c = 'ا';
                if (c == 'ة') c = 'ه';
                offsets[normalized.length()] = i;
                normalized.append(c);
            }
            int first = 0, last = normalized.length();
            while (first < last && Character.isWhitespace(normalized.charAt(first))) first++;
            while (last > first && (Character.isWhitespace(normalized.charAt(last - 1))
                    || "؟?!.،".indexOf(normalized.charAt(last - 1)) >= 0)) last--;
            start = first;
            key = normalized.substring(first, last);
        }
        String body(Matcher match, int group) {
            String value = match.group(group);
            return value == null || value.isEmpty() ? "" : raw.substring(offsets[start + match.start(group)]).trim();
        }
    }

    static Assistant parse(String input) {
        CommandKey cmd = new CommandKey(input);
        String key = cmd.key;
        // Exact question forms only: count requests must not disclose draft text.
        if (key.matches("(?:كم|ايش|اش|وش|ما|ما هي|اعرض|وريني|عندي)? ?(?:مهامي|المهام|المهام المفتوحه|باقي علي|عندي اليوم|عندي|باقي|بقي|عندي مهام|مهمه عندي)|ملخص(?: اليوم| مهامي)?|لخص مهامي"
                + "|(?:ايش|اش|وش|كم) (?:معي اليوم|علي اليوم|باقي لي|باقي معي|باقي علينا|عندي من مهام|باقي من المهام|المهام اللي باقيه|مسوده دين عندي|مسودات دين عندي|دين عندي|ديون عندي)"
                + "|(?:شوف|وريني|اعرض) (?:ملخص المهام|قائمه مهامي)|(?:لخص|ملخص) (?:المهام|قائمتي)"))
            return new Assistant(Action.SUMMARY, "");
        // Reading aloud needs an explicit read verb and excludes financial drafts.
        if (key.matches("(?:اقرا|اقرا لي|اقرا لي كل|اسرد|اسمعني|سمعني|سمعني كل) (?:مهامي|المهام|المهام المفتوحه|المهام اللي باقيه|مهامي المفتوحه)"
                + "|(?:اقرا|اسمعني|سمعني) (?:ايش|وش) باقي علي"))
            return new Assistant(Action.READ, "");
        if (key.matches("(مت[يى]|ايش|ما هو|كم باقي (علي|على))? ?(التذكير|التنبيه|الموعد)( القادم| الجاي| التالي)?|مت[يى] تذكرني(?: اليوم)?|مواعيد التذكير"
                + "|(?:مت[يى]|ايش|اش|وش) (?:موعد التذكير|موعد التنبيه|التذكير حق اليوم|التنبيه حق اليوم|موعد التذكير الجاي|موعد التنبيه الجاي)"))
            return new Assistant(Action.NEXT, "");
        if (key.matches("مساعده|الاوامر|ايش تقدر تعمل|ساعدني|مرحبا|السلام عليكم|(?:ايش|اش|وش) (?:تقدر تسوي|تسوي|وظيفتك)|كيف (?:استخدمك|اشتغل معك)|ماذا تستطيع"))
            return new Assistant(Action.HELP, "");
        Matcher note = NOTE.matcher(key);
        if (note.matches()) {
            String body = cmd.body(note, 1);
            return new Assistant(Action.TASK, body.isEmpty() ? "" : "ملاحظة: " + body);
        }
        Matcher list = ADD_TO_LIST.matcher(key);
        if (list.matches()) return new Assistant(Action.TASK, cmd.body(list, 1));
        Matcher match = ADD.matcher(key);
        if (match.matches()) {
            // A bare noun ending with a question mark is not an addition request.
            if (match.start(1) == 0 && (cmd.raw.endsWith("؟") || cmd.raw.endsWith("?")))
                return new Assistant(Action.UNKNOWN, cmd.raw);
            String type = match.group(1), body = cmd.body(match, 2);
            boolean debt = type.equals("مسوده دين") || type.startsWith("دين") || type.equals("الدين");
            if (type.equals("ملاحظه") && !body.isEmpty()) body = "ملاحظة: " + body;
            return new Assistant(debt ? Action.DEBT : Action.TASK, body);
        }
        // Unknown or ambiguous commands (including individual timed reminders,
        // deletion, payments, calling/messaging and external app requests) are
        // not auto-converted to drafts or executed.
        return new Assistant(Action.UNKNOWN, cmd.raw);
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
