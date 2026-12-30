#pragma once
#include <jni.h>
#include <math.h>
#include <stdint.h>

// One 6x6x6 volume, ordered X/Y/Z as in CubicSampler. The renderer supplies
// live colors, so the native side never retains biome, camera or world state.
static jboolean JNICALL biomeColors(JNIEnv *env, jclass cls, jdouble x, jdouble y, jdouble z,
                                   jbyteArray indices, jdoubleArray colors, jint count,
                                   jdoubleArray output) {
#pragma clang fp contract(off)
    if (!indices || !colors || !output || count < 1 || count > 216 ||
        !(x >= 0 && x <= 1 && y >= 0 && y <= 1 && z >= 0 && z <= 1) ||
        (*env)->GetArrayLength(env, indices) < 216 ||
        (*env)->GetArrayLength(env, colors) < 3*count ||
        (*env)->GetArrayLength(env, output) < 3) return JNI_FALSE;
    jbyte volume[216];
    double rgb[216*3];
    (*env)->GetByteArrayRegion(env, indices, 0, 216, volume);
    (*env)->GetDoubleArrayRegion(env, colors, 0, count*3, rgb);
    if ((*env)->ExceptionCheck(env)) return JNI_FALSE;
    const double kernel[] = {0,1,4,6,4,1,0};
    double wx[6], wy[6], wz[6];
    for (int i=0; i<6; ++i) {
        double base = kernel[i+1], slope = kernel[i]-base;
        wx[i] = base+x*slope;
        wy[i] = base+y*slope;
        wz[i] = base+z*slope;
    }
    double sum = 0, result[3] = {0};
    int n = 0;
    for (int a=0; a<6; ++a)
        for (int b=0; b<6; ++b)
            for (int c=0; c<6; ++c) {
                unsigned index = (uint8_t)volume[n++];
                if (index >= (unsigned)count) return JNI_FALSE;
                double weight = wx[a]*wy[b]*wz[c];
                sum += weight;
                for (int k=0; k<3; ++k) result[k] += rgb[index*3+k]*weight;
            }
    double inv = 1.0/sum;
    for (int k=0; k<3; ++k) result[k] *= inv;
    (*env)->SetDoubleArrayRegion(env, output, 0, 3, result);
    return !(*env)->ExceptionCheck(env);
}
