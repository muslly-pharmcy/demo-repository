package com.musaly.jais.runtimeqa;

/** Test-only package: no launcher, no initializer, no production use. */
final class JaisRuntimeNative {
    private JaisRuntimeNative() {}
    static void loadForVerifiedQa(){System.loadLibrary("musaly_jais_link");}
    static native byte[][] runQa(byte[] verifiedPrivatePathUtf8);
    static native void cancel();
}
