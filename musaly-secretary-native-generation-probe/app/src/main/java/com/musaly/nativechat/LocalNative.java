package com.musaly.nativechat;

/** Same JNI symbols/signatures as native generation compilation proof.
 * Explicit load only via qualified provider after model verification/preflight. */
final class LocalNative {
    private LocalNative() {}
    private static volatile boolean loaded;
    static synchronized void init(){
        if(!loaded){System.loadLibrary("musaly_local_dialogue");loaded=true;}
    }
    static boolean loaded(){return loaded;}
    static native byte[] generate(byte[] privateVerifiedPathUtf8,byte[][] rolesUtf8,byte[][] messagesUtf8,long ticket);
    static native void cancel(long ticket);
}
