package com.musaly.secretary;

import java.util.List;

public final class ContextCheck {
    public static void main(String[] args) {
        class Capture implements ConversationSession.LocalModel {
            String input;
            public ConversationSession.ModelState state(){return ConversationSession.ModelState.READY;}
            public ConversationSession.Result generateFinal(List<ConversationSession.Message> prompt,
                    ConversationSession.Cancellation token) {
                input=prompt.get(prompt.size()-1).text;
                return new ConversationSession.Result(ConversationSession.Completion.FINAL,"اقتراح مؤقت");
            }
        }
        Capture model=new Capture();
        ConversationSession chat=new ConversationSession(model);
        String note="استخدم لهجة عدن", message="كيف أرتب وقتي؟";
        chat.run(chat.begin(message));
        check(message.equals(model.input));
        chat.clear();
        chat.run(chat.begin(message,note));
        check(model.input.contains(note));
        check(chat.history().get(0).text.equals(message));
        chat.clear();
        check(chat.history().isEmpty());
        chat.run(chat.begin(message,""));
        check(message.equals(model.input));
        check(chat.begin(message,"x".repeat(241)).status==ConversationSession.Status.TOO_LONG);
        System.out.println("PASS opt-in note transport, no injection by default, removal, limit (fake model)");
    }

    static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }
}
