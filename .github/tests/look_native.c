/*
 * The streaming library's native side, as far as drawing the app's screens needs it: they read the
 * stream settings while they open, and that loads it. Only the "look" job of the build uses this.
 */
#include <jni.h>

JNIEXPORT void JNICALL Java_com_limelight_nvstream_jni_MoonBridge_init(JNIEnv *env, jclass type) {
    (void) env;
    (void) type;
}
