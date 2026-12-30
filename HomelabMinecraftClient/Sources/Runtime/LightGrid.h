#pragma once
#include <jni.h>
#include <math.h>
#include <stdint.h>
#include <stdbool.h>
#include <string.h>

// Match Vector3f.lerp even on JOML builds with the FMA option disabled.
// Keep implicit contraction disabled to preserve Java rounding elsewhere.
static inline float gridLerp(float a, float b, float t, bool fused) {
#pragma clang fp contract(off)
    return fused ? fmaf(b-a, t, a) : (b-a)*t+a;
}

static inline float gridClamp(float x) {
    return x < 0 ? 0 : x > 1 ? 1 : x;
}

// Only for the standard overworld's identity adjustLightmapColors.
// Layout: 16 live brightness samples, sky and torch factors, sky RGB,
// world darkening, night vision, darkness, gamma, JOML FMA mode.
static bool lightGrid(const float *p, uint32_t *dst) {
#pragma clang fp contract(off)
    for (int i = 0; i < 26; ++i)
        if (!isfinite(p[i]) || fabsf(p[i]) > 16) return false;
    const bool fused = p[25] != 0;
    float torch[16][3];
    for (int x = 0; x < 16; ++x) {
        float t = p[x]*p[17];
        torch[x][0] = t;
        torch[x][1] = t*((t*0.6f+0.4f)*0.6f+0.4f);
        torch[x][2] = t*(t*t*0.6f+0.4f);
    }
    for (int y=0; y<16; ++y) {
        float sky = p[y]*p[16];
        for (int x=0; x<16; ++x) {
            float c[3];
            for (int k=0; k<3; ++k) {
                float a = gridLerp(torch[x][k]+p[18+k]*sky, .75f, .04f, fused);
                if (p[21] > 0) a = gridLerp(a, a*(k == 0 ? .7f : .6f), p[21], fused);
                c[k] = a;
            }
            if (p[22] > 0) {
                float peak = fmaxf(c[0], fmaxf(c[1],c[2]));
                if (peak < 1) {
                    if (fabsf(peak) < 1.e-10f) return false;
                    float scale = 1.f/peak;
                    for (int k=0; k<3; ++k) c[k] = gridLerp(c[k],c[k]*scale,p[22],fused);
                }
            }
            uint32_t rgba = 0xff000000u;
            for (int k=0; k<3; ++k) {
                float v = gridClamp(c[k] - fmaxf(0,p[23]));
                float a = 1.f-v;
                float gamma = gridLerp(v,1.f-a*a*a*a,p[24],fused);
                float out = gridClamp(gridLerp(gamma,.75f,.04f,fused));
                rgba |= ((uint32_t)(out*255.f)) << (8*k);
            }
            dst[y*16+x] = rgba;
        }
    }
    return true;
}

static jboolean JNICALL fillLightGrid(JNIEnv *env, jclass cls, jfloatArray inputs, jobject pixels) {
    (void)cls;
    if (!inputs || !pixels || (*env)->GetArrayLength(env, inputs) != 26 ||
        (*env)->GetDirectBufferCapacity(env, pixels) != 1024) return JNI_FALSE;
    void *out = (*env)->GetDirectBufferAddress(env, pixels);
    if (!out) return JNI_FALSE;
    float params[26];
    uint32_t colors[256];
    (*env)->GetFloatArrayRegion(env, inputs, 0, 26, params);
    if ((*env)->ExceptionCheck(env) || !lightGrid(params, colors)) return JNI_FALSE;
    memcpy(out, colors, sizeof(colors));
    return JNI_TRUE;
}

// DataLayer stores X in the low bits, then Z, then Y. Expand the two
// visible layers together, outside the per-block render dispatch.
static jboolean JNICALL sectionLights(JNIEnv *env, jclass cls, jbyteArray sky, jint sd,
                                     jbyteArray block, jint bd, jintArray packed) {
    if (!packed || (*env)->GetArrayLength(env, packed) != 4096 ||
        (sky && (*env)->GetArrayLength(env, sky) != 2048) ||
        (block && (*env)->GetArrayLength(env, block) != 2048) ||
        (unsigned)sd > 15 || (unsigned)bd > 15) return JNI_FALSE;
    uint8_t s[2048], b[2048];
    if (sky) (*env)->GetByteArrayRegion(env, sky, 0, 2048, (jbyte *)s);
    else memset(s, sd * 17, sizeof s);
    if (block) (*env)->GetByteArrayRegion(env, block, 0, 2048, (jbyte *)b);
    else memset(b, bd * 17, sizeof b);
    if ((*env)->ExceptionCheck(env)) return JNI_FALSE;
    jint *out = (*env)->GetPrimitiveArrayCritical(env, packed, NULL);
    if (!out) return JNI_FALSE;
    for (int i=0; i<2048; ++i) {
        out[2*i]   = ((s[i]&15)<<20) | ((b[i]&15)<<4);
        out[2*i+1] = ((s[i]>>4)<<20) | (b[i]&240);
    }
    (*env)->ReleasePrimitiveArrayCritical(env, packed, out, 0);
    return JNI_TRUE;
}
