package com.musaly.nativechat;

/** Compile-only JNI ABI declaration. No launcher, no library load, no invocation.
 *  Future implementation must qualify explicit model import and verified private
 *  path, ABI/RAM/storage preflight, and worker lifecycle before calling JNI.
 */
final class LocalNative {
    private LocalNative() {}
    private static native byte[] generate(byte[] privateVerifiedPathUtf8, byte[][] rolesUtf8,
                                          byte[][] messagesUtf8, long ticket);
    private static native void cancel(long ticket);
}
