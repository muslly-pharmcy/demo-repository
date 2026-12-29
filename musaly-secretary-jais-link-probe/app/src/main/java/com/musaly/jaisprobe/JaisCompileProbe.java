package com.musaly.jaisprobe;
/** Compile-only symbol declaration. No launcher, native load, or invocation. */
final class JaisCompileProbe {
    private JaisCompileProbe() {}
    private static native boolean linkApi();
}
