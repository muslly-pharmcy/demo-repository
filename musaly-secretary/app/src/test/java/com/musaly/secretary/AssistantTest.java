package com.musaly.secretary;
import static org.junit.Assert.*;
import static com.musaly.secretary.Assistant.Action.*;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class AssistantTest {
    @Test public void adaniLocalPhrases() {
        for (String cmd : new String[]{"إيش علي اليوم؟","إيش باقي لي؟","اش معي اليوم","وش باقي معي","كم مسودات دين عندي","شوف ملخص المهام"})
            assertEquals(cmd,SUMMARY,Assistant.parse(cmd).action);
        for (String cmd : new String[]{"سمعني المهام اللي باقية","سمعني إيش باقي علي"})
            assertEquals(cmd,READ,Assistant.parse(cmd).action);
        for (String cmd : new String[]{"إيش موعد التذكير الجاي؟","متى تذكرني اليوم؟","إيش التنبيه حق اليوم؟"})
            assertEquals(cmd,NEXT,Assistant.parse(cmd).action);
        for (String cmd : new String[]{"إيش تقدر تسوي؟","كيف أستخدمك؟","ماذا تستطيع؟"})
            assertEquals(cmd,HELP,Assistant.parse(cmd).action);
    }
    @Test public void localListAliasesAndNotes() {
        Assistant a=Assistant.parse("حط لي في المهام مراجعة المخزون");
        assertEquals(TASK,a.action);assertEquals("مراجعة المخزون",a.body);
        a=Assistant.parse("ضيف لي على قائمة المهام ترتيب الدفاتر");
        assertEquals(TASK,a.action);assertEquals("ترتيب الدفاتر",a.body);
        a=Assistant.parse("اكتب عندي مهمة ترتيب المستندات");
        assertEquals(TASK,a.action);assertEquals("ترتيب المستندات",a.body);
        a=Assistant.parse("دون لي ملاحظة: مراجعة الورقة");
        assertEquals(TASK,a.action);assertEquals("ملاحظة: مراجعة الورقة",a.body);
        a=Assistant.parse("سجل لي معلومة: الملف جاهز");
        assertEquals(TASK,a.action);assertEquals("ملاحظة: الملف جاهز",a.body);
        a=Assistant.parse("سجل مسودة مهمة مراجعة الأوراق");
        assertEquals(TASK,a.action);assertEquals("مراجعة الأوراق",a.body);
    }
    @Test public void explicitDebtAndAmbiguousDraft() {
        Assistant a=Assistant.parse("سجل لي الدين للمراجعة");
        assertEquals(DEBT,a.action);assertEquals("للمراجعة",a.body);
        assertEquals(DEBT,Assistant.parse("سجل لي مسودة دين للمراجعة").action);
        for (String cmd : new String[]{"سجل مسودة للمراجعة","مسودة جديدة","دين فلان؟","مهمة جديدة؟"})
            assertEquals(cmd,UNKNOWN,Assistant.parse(cmd).action);
    }
    @Test public void retainsOriginalBodyAndHandlesEmptySeparators() {
        Assistant a=Assistant.parse("أَضِفْ مُهمّةً: إنهاء مُراجعة أحمد، غدًا!");
        assertEquals(TASK,a.action);assertEquals("إنهاء مُراجعة أحمد، غدًا!",a.body);
        for (String cmd : new String[]{"أضف مهمة:","أضف مهمة:  ...","حط لي في المهام:","ملاحظة:"}) {
            assertEquals(cmd,TASK,Assistant.parse(cmd).action);
            assertEquals(cmd,"",Assistant.parse(cmd).body);
        }
        assertEquals(UNKNOWN,Assistant.parse(null).action);
    }
    @Test public void nonLocalOrMultiActionRequestsNeverExecute() {
        for (String cmd : new String[]{"اتصل بأحمد","ارسل رسالة واتساب","احذف كل المهام","ادفع الفاتورة","سدّد الدين","افتح المتصفح","اقرأ بيانات الهاتف","اربط النظام السحابي","ذكرني الساعة السادسة","لا تضف مهمة مراجعة الأوراق","اقرأ مهامي ثم احذفها","اقرأ ديوني"})
            assertEquals(cmd,UNKNOWN,Assistant.parse(cmd).action);
        Assistant a=Assistant.parse("أضف مهمة اتصل بالمورد");
        assertEquals(TASK,a.action);assertEquals("اتصل بالمورد",a.body);
    }
    @Test public void addTask() {
        Assistant a = Assistant.parse("أضف مهمة مراجعة المخزون");
        assertEquals(TASK,a.action);
        assertEquals("مراجعة المخزون",a.body);
    }
    @Test public void retainsArabic() {
        assertEquals("إنهاء مُراجعة أحمد",Assistant.parse("أَضِف مُهمّة: إنهاء مُراجعة أحمد").body);
    }
    @Test public void debtOnlyDraft() {
        Assistant a = Assistant.parse("سجل مسودة دين للمراجعة");
        assertEquals(DEBT,a.action);
        assertEquals("للمراجعة",a.body);
    }
    @Test public void emptyTaskNeedsDetails() {
        assertEquals("",Assistant.parse("أضف مهمة").body);
    }
    @Test public void dialect() {
        for (String cmd : new String[]{"إيش باقي عليّ؟","ايش مهامي","كم مهمة عندي","ملخص اليوم","لخّص مهامي"})
            assertEquals(cmd,SUMMARY,Assistant.parse(cmd).action);
    }
    @Test public void explicitRead() {
        assertEquals(READ,Assistant.parse("اقرأ لي مهامي").action);
    }
    @Test public void noDeletion() {
        assertEquals(UNKNOWN,Assistant.parse("احذف مهامي").action);
        assertEquals(UNKNOWN,Assistant.parse("سدد الدين").action);
    }
    @Test public void unknownTime() {
        assertEquals(UNKNOWN,Assistant.parse("ذكرني بعد خمس دقائق").action);
    }
    @Test public void asksNext() {
        assertEquals(NEXT,Assistant.parse("متى التذكير القادم؟").action);
        assertEquals(NEXT,Assistant.parse("متى التنبيه الجاي").action);
    }
    @Test public void midnight() {
        assertTrue(Assistant.next(Instant.parse("2026-12-29T21:00:00Z")).contains("اليوم الساعة 13:30"));
    }
    @Test public void slotBoundaries() {
        assertTrue(Assistant.next(Instant.parse("2026-12-29T10:30:00Z")).contains("17:00"));
        assertTrue(Assistant.next(Instant.parse("2026-12-29T14:00:00Z")).contains("21:00"));
        assertTrue(Assistant.next(Instant.parse("2026-12-29T18:00:00Z")).contains("غدًا"));
    }
    @Test public void summaryDoesNotReadDetails() {
        List<Draft> d = Arrays.asList(new Draft(false,"اختبار",false),
                new Draft(true,"مالي",false),new Draft(false,"منتهية",true));
        assertFalse(Assistant.summary(d,false).contains("اختبار"));
        assertTrue(Assistant.summary(d,true).contains("اختبار"));
        assertFalse(Assistant.summary(d,true).contains("مالي"));
        assertFalse(Assistant.summary(d,true).contains("منتهية"));
    }
    @Test public void emptyReading() {
        assertTrue(Assistant.summary(Collections.emptyList(),true).contains("ما عندك"));
    }
    @Test public void readOnlyFive() {
        List<Draft> list = new java.util.ArrayList<>();
        for (int i=0;i<6;i++) list.add(new Draft(false,"item"+i,false));
        assertFalse(Assistant.summary(list,true).contains("item0"));
        assertTrue(Assistant.summary(list,true).contains("item5"));
    }
}
