#pragma once
#include <jni.h>
#include <dispatch/dispatch.h>
#include <math.h>
#include <stdint.h>
#include <string.h>

// TemplateMesh and NEW_ENTITY have nine words. BLOCK omits the overlay word.
// The source stays immutable. The output belongs to the render thread.
static inline float meshDot(const float *v, int stride, float x, float y, float z) {
    return v[0] * x + v[stride] * y + v[2 * stride] * z;
}

static inline uint32_t meshNormal(float n) {
    return (uint8_t)(int)(fmaxf(-1, fminf(1, n)) * 127);
}

static inline uint32_t meshChannel(uint32_t c, float tint, float diffuse) {
    float value = (c & 255) / 255.f * tint * diffuse * 255.f;
    return (uint32_t)fminf(255, fmaxf(0, value));
}

static void transformMesh(const jint *src, jint count, int firstVertex, const float *state, int light,
                          int overlay, int stride, unsigned char *output) {
    const float *normal = state + 16, *sun = state + 25, *fill = state + 28;
    int boundary = 0;
    float up = state[35];
    float flat = fminf(1, .4f + .6f * (fmaxf(0, sun[1] * up) + fmaxf(0, fill[1] * up)));
    for (int i = 0; i < count; i += 9) {
        // Every slice independently finds its initial shading mode.
        while (boundary < state[36] && state[37 + boundary] <= firstVertex + i / 9) boundary++;
        uint32_t v[9];
        float p[3], q[3];
        memcpy(v, src + i, sizeof v);
        memcpy(p, v, sizeof p);
        for (int k = 0; k < 3; k++)
            q[k] = meshDot(state + k, 4, p[0], p[1], p[2]) + state[12 + k];
        memcpy(v, q, sizeof q);
        float x = (int8_t)v[8] / 127.f, y = (int8_t)(v[8] >> 8) / 127.f;
        float z = (int8_t)(v[8] >> 16) / 127.f;
        float nx = meshDot(normal, 3, x, y, z), ny = meshDot(normal + 1, 3, x, y, z);
        float nz = meshDot(normal + 2, 3, x, y, z);
        v[8] = meshNormal(nx) | meshNormal(ny) << 8 | meshNormal(nz) << 16;
        float diffuse = (boundary & 1) ? flat : fminf(1, .4f + .6f * (fmaxf(0, meshDot(sun, 1, nx, ny, nz))
                                             + fmaxf(0, meshDot(fill, 1, nx, ny, nz))));
        uint32_t c = v[3];
        v[3] = meshChannel(c, state[31], diffuse) | meshChannel(c >> 8, state[32], diffuse) << 8
             | meshChannel(c >> 16, state[33], diffuse) << 16 | meshChannel(c >> 24, state[34], 1) << 24;
        if (overlay >= 0) v[6] = overlay;
        if (light >= 0) {
            uint32_t block = v[7] & 0xfff0, sky = v[7] & 0xfff00000;
            uint32_t b = light & 0xfff0, s = light & 0xfff00000;
            v[7] = (b > block ? b : block) | (s > sky ? s : sky);
        }
        if (stride == 32) {
            v[6] = v[7];
            v[7] = v[8];
        }
        memcpy(output + (size_t)(i / 9) * stride, v, stride);
    }
}

typedef struct {
    const jint *source;
    const float *state;
    int count, light, overlay, stride;
    unsigned char *output;
} MeshSlices;

static void transformSlice(void *context, size_t index) {
    const MeshSlices *mesh = context;
    int offset = (int)index * mesh->count;
    transformMesh(mesh->source + offset, mesh->count, offset / 9, mesh->state, mesh->light, mesh->overlay,
                  mesh->stride, mesh->output + (size_t)(offset / 9) * mesh->stride);
}

static jboolean JNICALL meshBatch(JNIEnv *env, jclass cls, jintArray data, jfloatArray params,
                                  jint light, jint overlay, jint stride, jobject target) {
    if (!data || !params || !target || (*env)->GetArrayLength(env, params) != 165) return JNI_FALSE;
    jsize n = (*env)->GetArrayLength(env, data);
    if ((stride != 32 && stride != 36) || n <= 0 || n > 9 * 65536 || n % 9 ||
        (*env)->GetDirectBufferCapacity(env, target) < (jlong)(n / 9) * stride) return JNI_FALSE;
    unsigned char *output = (*env)->GetDirectBufferAddress(env, target);
    if (!output) return JNI_FALSE;
    float state[165];
    (*env)->GetFloatArrayRegion(env, params, 0, 165, state);
    if ((*env)->ExceptionCheck(env) || !(state[36] >= 0 && state[36] <= 128)) return JNI_FALSE;
    // Avoid dispatch overhead for small parts. Never wait for other workers
    // while holding a critical JVM array. Each worker writes a disjoint range.
    if (n >= 9 * 16384 && n % 36 == 0) {
        jint *vertices = (*env)->GetIntArrayElements(env, data, NULL);
        if (!vertices) return JNI_FALSE;
        MeshSlices mesh = {vertices, state, n / 4, light, overlay, stride, output};
        dispatch_apply_f(4, DISPATCH_APPLY_AUTO, &mesh, transformSlice);
        (*env)->ReleaseIntArrayElements(env, data, vertices, JNI_ABORT);
        return JNI_TRUE;
    }
    const jint *source = (*env)->GetPrimitiveArrayCritical(env, data, NULL);
    if (!source) return JNI_FALSE;
    transformMesh(source, n, 0, state, light, overlay, stride, output);
    (*env)->ReleasePrimitiveArrayCritical(env, data, (void *)source, JNI_ABORT);
    return JNI_TRUE;
}
