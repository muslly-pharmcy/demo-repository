package com.musaly.secretary;
import static org.junit.Assert.*;
import static com.musaly.secretary.Assistant.Action.*;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class AssistantTest {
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
