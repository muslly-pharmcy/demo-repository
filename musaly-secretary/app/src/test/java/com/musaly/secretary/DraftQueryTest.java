package com.musaly.secretary;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class DraftQueryTest {
    private final Draft open = new Draft(false,"مراجعة المخزون",false);
    private final Draft done = new Draft(false,"مراجعة الطلبات",true);
    private final Draft debt = new Draft(true,"مُراجعة عامة",false);
    private final List<Draft> drafts = Arrays.asList(open,done,debt);

    @Test public void newestFirstWithoutMutation() {
        assertEquals(Arrays.asList(debt,done,open),DraftQuery.select(drafts,0,""));
        assertEquals(Arrays.asList(open,done,debt),drafts);
    }
    @Test public void openAndDoneExcludeDebt() {
        assertEquals(Arrays.asList(open),DraftQuery.select(drafts,1,""));
        assertEquals(Arrays.asList(done),DraftQuery.select(drafts,2,""));
        assertEquals(Arrays.asList(debt),DraftQuery.select(drafts,3,""));
    }
    @Test public void ArabicSearchCombinesWithFilter() {
        assertEquals(Arrays.asList(debt,done,open),DraftQuery.select(drafts,0," مُرَاجَعَة "));
        assertEquals(Arrays.asList(open),DraftQuery.select(drafts,1,"المخزون"));
        assertTrue(DraftQuery.select(drafts,1,"الطلبات").isEmpty());
    }
    @Test public void preservesOriginalItemsAndStatus() {
        assertSame(open,DraftQuery.select(drafts,1,"").get(0));
        open.done = true;
        assertTrue(DraftQuery.select(drafts,1,"").isEmpty());
        assertEquals(Arrays.asList(done,open),DraftQuery.select(drafts,2,""));
        assertFalse(debt.done);
    }
    @Test public void LatinSearchIgnoresCase() {
        Draft latin = new Draft(false,"Review Stock",false);
        assertEquals(Arrays.asList(latin),DraftQuery.select(Arrays.asList(latin),1," STOCK "));
    }
}
