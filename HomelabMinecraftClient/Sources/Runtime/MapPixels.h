#pragma once
#include <jni.h>
#include <stdint.h>

// NativeImage.setPixelRGBA stores the packed map color verbatim on arm64.
// Read a live palette at every refresh, including modded color definitions.
static jboolean JNICALL mapPixels(JNIEnv *env, jclass cls, jbyteArray indices, jintArray colors, jobject buffer) {
    enum { pixels = 128*128 };
    if (!indices || !colors || !buffer ||
        (*env)->GetArrayLength(env, indices) != pixels || (*env)->GetArrayLength(env, colors) != 256 ||
        (*env)->GetDirectBufferCapacity(env, buffer) != pixels*4) return JNI_FALSE;
    jint *out = (*env)->GetDirectBufferAddress(env, buffer);
    if (!out || ((uintptr_t)out & 3)) return JNI_FALSE;
    jint palette[256];
    jbyte ids[pixels];
    (*env)->GetIntArrayRegion(env, colors, 0, 256, palette);
    if ((*env)->ExceptionCheck(env)) return JNI_FALSE;
    (*env)->GetByteArrayRegion(env, indices, 0, pixels, ids);
    if ((*env)->ExceptionCheck(env)) return JNI_FALSE;
    for (int i=0; i<pixels; i++) out[i] = palette[(uint8_t)ids[i]];
    return JNI_TRUE;
}
