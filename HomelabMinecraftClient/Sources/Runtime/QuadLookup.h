#pragma once
#include <jni.h>
#include <stdint.h>
#include <string.h>

// Match QuadCache.Store.slot exactly, including raw float words, signed
// integer fields and Java's 32-bit hash overflow. No native state survives.
static jint JNICALL quadSlot(JNIEnv *e, jclass cls, jintArray table, jintArray data,
                             jfloatArray geometry, jintArray attributes) {
    if (!table || !data || !geometry || !attributes ||
        (*e)->GetArrayLength(e, geometry) != 25 ||
        (*e)->GetArrayLength(e, attributes) != 25 ||
        (*e)->GetArrayLength(e, table) != 524288) return -1;
    jsize records = (*e)->GetArrayLength(e, data) / 58;
    jfloat floats[25];
    jint key[25];
    (*e)->GetFloatArrayRegion(e, geometry, 0, 25, floats);
    (*e)->GetIntArrayRegion(e, attributes, 0, 25, key);
    memcpy(key, floats, 10 * sizeof(jint));
    memcpy(key + 11, floats + 11, 5 * sizeof(jint));
    memcpy(key + 21, floats + 21, 4 * sizeof(jint));
    uint32_t h = 1;
    for (int j = 0; j < 25; ++j) h = 31u * h + (uint32_t)key[j];
    uint32_t i = (h ^ (h >> 16)) & 524287u;
    jint found = -1;
    // JNI allows nested critical pairs. Bound probes and fall back to Java
    // outside the pinned region on exceptional clusters or malformed inputs.
    const jint *t = (*e)->GetPrimitiveArrayCritical(e, table, NULL);
    if (!t) return -1;
    const jint *s = (*e)->GetPrimitiveArrayCritical(e, data, NULL);
    if (s) {
        for (int probes = 0; probes < 64; ++probes) {
            jint entry = t[i];
            if (entry <= 0 || entry > records) break;
            if (memcmp(key, s + (entry - 1) * 58, sizeof(key)) == 0) {
                found = (jint)i;
                break;
            }
            i = (i + 1u) & 524287u;
        }
        (*e)->ReleasePrimitiveArrayCritical(e, data, (void *)s, JNI_ABORT);
    }
    (*e)->ReleasePrimitiveArrayCritical(e, table, (void *)t, JNI_ABORT);
    return found;
}
