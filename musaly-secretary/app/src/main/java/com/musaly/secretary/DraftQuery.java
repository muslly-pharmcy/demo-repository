package com.musaly.secretary;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Read-only display filter; always retain the underlying Draft references. */
final class DraftQuery {
    static List<Draft> select(List<Draft> drafts, int filter, String text) {
        String needle = normalize(text);
        ArrayList<Draft> result = new ArrayList<>();
        for (int i = drafts.size()-1; i >= 0; i--) {
            Draft draft = drafts.get(i);
            boolean kind = filter == 1 ? !draft.debt && !draft.done
                    : filter == 2 ? !draft.debt && draft.done
                    : filter == 3 ? draft.debt : true;
            if (kind && normalize(draft.text).contains(needle)) result.add(draft);
        }
        result.sort((a,b) -> Boolean.compare(b.urgent,a.urgent));
        return result;
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT)
                .replaceAll("[ً-ْٰـ]", "").replaceAll("[إأآٱ]", "ا").replace('ة','ه');
    }

    private DraftQuery() {}
}
