package com.musaly.probe;

/** Build-only JNI contract; intentionally no library load or invocation. */
final class LinkOnly {
    private LinkOnly() {}
    static native String nativeBuildInfo();
}
