#pragma once
#include <jni.h>
#include <string.h>

static jboolean modScanEqual(JNIEnv *env, jclass cls, jobject left, jobject right) {
    (void)cls;
    if (!left || !right) return JNI_FALSE;
    jlong size = (*env)->GetDirectBufferCapacity(env, left);
    if (size <= 0 || size > 256 * 1024 || size != (*env)->GetDirectBufferCapacity(env, right))
        return JNI_FALSE;
    const void *a = (*env)->GetDirectBufferAddress(env, left);
    const void *b = (*env)->GetDirectBufferAddress(env, right);
    return a && b && memcmp(a, b, (size_t)size) == 0 ? JNI_TRUE : JNI_FALSE;
}
