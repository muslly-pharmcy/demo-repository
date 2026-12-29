package com.musaly.secretary;

import org.junit.Test;
import static org.junit.Assert.*;

public class DraftTest {
    @Test public void preservesLegacyTextAndColons() {
        assertEquals("اتصال: غدًا", Draft.fromLine("مهمة: اتصال: غدًا").text);
        assertEquals("ملاحظة", Draft.fromLine("ملاحظة").text);
    }
    @Test public void multilineInputCannotCreateNewRecord() {
        Draft d = new Draft(false, "  أول\nمسودة دين: تجربة  ", false);
        assertEquals("مهمة: أول مسودة دين: تجربة", d.line());
        assertFalse(Draft.fromLine(d.line()).debt);
    }
    @Test public void debtIsNeverMarkedPaid() {
        Draft d = Draft.fromLine("مسودة دين: مراجعة");
        assertTrue(d.debt);
        assertFalse(d.done);
        assertEquals("مسودة دين: مراجعة", d.line());
    }
    @Test public void completionSurvivesRestart() {
        Draft d = Draft.fromLine("مهمة: مراجعة");
        d.done = true;
        assertTrue(Draft.fromLine(d.line()).done);
    }
}
