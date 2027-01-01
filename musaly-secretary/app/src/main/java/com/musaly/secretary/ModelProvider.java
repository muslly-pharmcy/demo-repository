package com.musaly.secretary;

interface ModelProvider extends ConversationSession.LocalModel {
    String modelLabel();
    void stop();
    default int contextChars(){ return 5600; }
    default int historyPairs(){ return 8; }
    default long timeoutMillis(){ return 180000L; }
}
