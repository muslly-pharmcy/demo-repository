#include <jni.h>
#include <llama.h>
extern "C" JNIEXPORT jstring JNICALL
Java_com_musaly_probe_LinkOnly_nativeBuildInfo(JNIEnv *env, jclass) {
    return env->NewStringUTF(llama_print_system_info());
}
