package com.musaly.secretary;

/** Synthetic held-out routing checks only. No model, no Android, no writes. */
public class AdenCommands {
    public static void main(String[] args) {
        String[][] samples={
            {"TASK","حط لي مهمة أرتب الكراتين بعد الدوام"},
            {"TASK","ضيف عندي في قائمتي شغل البرداية"},
            {"TASK","سجل لي ملاحظة: باقي كرتونين في المخزن"},
            {"TASK","خلّي مهمة أكلم صاحب الباص"},
            {"TASK","ياخي دوّن لي أراجع الكشف"},
            {"TASK","اعمل لي مسودة مهمة أشيك عالرفوف"},
            {"DEBT","سجّل عندي مسودة دين للمحل التجريبي"},
            {"DEBT","حط لي مسودة دين أراجعها لما أفضى"},
            {"DEBT","ضيف مسودة دين: أشيّك على الورقة"},
            {"SUMMARY","إش باقي معِي؟"},
            {"SUMMARY","إيش باقي علينا؟"},
            {"SUMMARY","كم باقي من المهام؟"},
            {"SUMMARY","ورّيني قائمة مهامي"},
            {"SUMMARY","إيش معانا ذلحين؟"},
            {"READ","سمّعني كل مهامي المفتوحة"},
            {"READ","اقرأ لي المهام اللي باقية"},
            {"NEXT","إش موعد التنبيه الجاي؟"},
            {"NEXT","متى التذكير حق اليوم؟"},
            {"HELP","إش وظيفتك؟"},
            {"UNKNOWN","سدّد من الصندوق وخلاص"},
            {"UNKNOWN","لا تسجل دين حتى أرجع لك"},
            {"UNKNOWN","شوف مَن عليه وكلمه واتساب"},
            {"UNKNOWN","باعدلها بعدين لا تحفظ شي"},
            {"UNKNOWN","احذف اللي امس وبعدين سمعني الباقي"}
        };
        int passed=0;
        for (String[] row : samples) {
            Assistant.Action action=Assistant.parse(row[1]).action;
            if (action.name().equals(row[0])) passed++;
            else System.out.println(row[1]+" expected "+row[0]+" got "+action);
        }
        System.out.println("Command routing only "+passed+"/"+samples.length);
    }
}
