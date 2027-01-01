package com.musaly.secretary;

/** Routes only explicit user input. Model text is never passed to this router. */
final class UnifiedRequestRouter {
    enum Kind { LOCAL, CHAT, INVALID }
    static final class Decision {
        final Kind kind;
        final Assistant local;
        final String message;
        Decision(Kind kind, Assistant local, String message) {
            this.kind=kind; this.local=local; this.message=message;
        }
    }
    static Decision routeProgramming(String raw){
        if(raw==null||raw.trim().isEmpty())return new Decision(Kind.INVALID,null,"اكتب سؤالًا برمجيًا أولًا.");
        if(raw.length()>1200)return new Decision(Kind.INVALID,null,"اختصر السؤال إلى ١٢٠٠ حرف.");
        // Code can contain words resembling local commands; never parse them as actions here.
        return new Decision(Kind.CHAT,null,null);
    }
    static Decision route(String raw) {
        if(raw==null||raw.trim().isEmpty())return new Decision(Kind.INVALID,null,"اكتب أو أمْلِ طلبًا أولًا.");
        if(raw.length()>1200)return new Decision(Kind.INVALID,null,"الرسالة أطول من ١٢٠٠ حرف.");
        Assistant a=Assistant.parse(raw);
        // Greetings and vague requests use the real model rather than a canned help response.
        if(a.action==Assistant.Action.UNKNOWN||a.action==Assistant.Action.HELP)
            return new Decision(Kind.CHAT,null,null);
        if(raw.length()>500)return new Decision(Kind.INVALID,null,"اختصر الأمر المحلي إلى ٥٠٠ حرف أو أقل.");
        return new Decision(Kind.LOCAL,a,null);
    }
}
