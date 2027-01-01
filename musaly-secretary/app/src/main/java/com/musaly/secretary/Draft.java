package com.musaly.secretary;

final class Draft {
    final boolean debt;
    String text;
    String worker="أنا", project="";
    String id = java.util.UUID.randomUUID().toString();
    java.time.Instant due, completed;
    boolean recorded, urgent;
    int duration;
    boolean done;

    Draft(boolean debt, String text, boolean done) {
        this.debt = debt;
        this.text = clean(text);
        this.done = done;
    }

    static String clean(String raw) {
        return raw.replace('\r', ' ').replace('\n', ' ').trim();
    }

    static Draft fromLine(String line) {
        boolean debt = line.startsWith("مسودة دين: ");
        boolean done = line.startsWith("منجزة: ");
        String prefix = debt ? "مسودة دين: " : done ? "منجزة: " : "مهمة: ";
        return new Draft(debt, line.startsWith(prefix) ? line.substring(prefix.length()) : line, done);
    }

    String line() {
        return (debt ? "مسودة دين: " : done ? "منجزة: " : "مهمة: ") + text;
    }
}

