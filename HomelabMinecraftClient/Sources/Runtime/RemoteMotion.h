#pragma once
#include <jni.h>
#include <math.h>

// Match Mth.rotLerp, including the -180 degree tie and Java's rounding.
static inline double remoteDelta(double degrees) {
    double d = fmod(degrees, 360.0);
    if (d >= 180.0) return d - 360.0;
    return d < -180.0 ? d + 360.0 : d;
}

static jboolean JNICALL remoteMotion(JNIEnv *env, jclass cls, jdoubleArray pose,
                                     jint steps, jint headSteps) {
#pragma clang fp contract(off)
    if (!pose || (*env)->GetArrayLength(env, pose) != 12 || steps < 0 || headSteps < 0)
        return JNI_FALSE;
    double v[12];
    (*env)->GetDoubleArrayRegion(env, pose, 0, 12, v);
    if ((*env)->ExceptionCheck(env)) return JNI_FALSE;
    // The first six values are x, y, z, yaw, pitch and head yaw.
    // The remaining six are the corresponding authoritative targets.
    if (steps) {
        double t = 1.0 / steps;
        for (int i = 0; i < 5; i++) {
            double d = v[i + 6] - v[i];
            v[i] += t * (i == 3 ? remoteDelta(d) : d);
        }
    }
    if (headSteps) v[5] += (1.0 / headSteps) * remoteDelta(v[11] - v[5]);
    for (int i = 0; i < 6; i++) if (!isfinite(v[i])) return JNI_FALSE;
    (*env)->SetDoubleArrayRegion(env, pose, 0, 6, v);
    return !(*env)->ExceptionCheck(env);
}
