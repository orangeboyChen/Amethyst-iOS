#pragma once
#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>

typedef struct { uint32_t key, base; } QuadSortEntry;

// Stable ordering preserves the draw order of coplanar transparent faces.
static void orderQuads(QuadSortEntry *entries, uint32_t count) {
    if (count <= 32) {
        for (uint32_t i = 1; i < count; ++i) {
            QuadSortEntry next = entries[i];
            uint32_t j = i;
            while (j && entries[j-1].key > next.key) {
                entries[j] = entries[j-1];
                --j;
            }
            entries[j] = next;
        }
        return;
    }
    QuadSortEntry *temp = entries + count;
    for (unsigned shift = 0; shift < 32; shift += 8) {
        uint32_t offsets[256] = {0};
        for (uint32_t i = 0; i < count; ++i)
            ++offsets[(entries[i].key >> shift) & 255];
        uint32_t sum = 0;
        for (unsigned i = 0; i < 256; ++i) {
            uint32_t size = offsets[i];
            offsets[i] = sum;
            sum += size;
        }
        for (uint32_t i = 0; i < count; ++i)
            temp[offsets[(entries[i].key >> shift) & 255]++] = entries[i];
        QuadSortEntry *swap = entries;
        entries = temp;
        temp = swap;
    }
}

static jboolean quadSort(JNIEnv *env, jclass cls, jobject vertices, jint vertexCount,
                         jint stride, jint width, jboolean orthographic, jobject indices) {
    #pragma clang fp contract(off)
    (void)cls;
    if (!vertices || !indices || vertexCount < 4 || (vertexCount & 3)
            || stride < 12 || (stride & 3) || (width != 2 && width != 4)
            || (width == 2 && vertexCount > 65536)) return JNI_FALSE;
    uint32_t count = (uint32_t)vertexCount / 4;
    if ((*env)->GetDirectBufferCapacity(env, vertices) < (jlong)vertexCount * stride
            || (*env)->GetDirectBufferCapacity(env, indices) < (jlong)count * 6 * width)
        return JNI_FALSE;
    const uint8_t *src = (*env)->GetDirectBufferAddress(env, vertices);
    uint8_t *dst = (*env)->GetDirectBufferAddress(env, indices);
    if (!src || !dst) return JNI_FALSE;
    QuadSortEntry local[32];
    QuadSortEntry *entries = count <= 32 ? local : malloc(2 * sizeof(*entries) * count);
    if (!entries) return JNI_FALSE;
    for (uint32_t i = 0; i < count; ++i, src += (size_t)stride * 4) {
        float a[3], b[3];
        memcpy(a, src, sizeof a);
        memcpy(b, src + (size_t)stride * 2, sizeof b);
        float x = (a[0] + b[0]) * 0.5f, y = (a[1] + b[1]) * 0.5f, z = (a[2] + b[2]) * 0.5f;
        float distance = orthographic ? -z : (x*x + y*y) + z*z;
        uint32_t bits;
        memcpy(&bits, &distance, sizeof bits);
        // Sodium 0.8.13 complements floatToComparableInt. Its small-sort
        // compares signed ints, whereas its four-pass radix sort is unsigned.
        uint32_t key = ~(bits ^ ((bits >> 31) ? 0x7fffffffu : 0));
        entries[i] = (QuadSortEntry){key ^ (count <= 80 ? 0x80000000u : 0), i*4};
    }
    orderQuads(entries, count);
    for (uint32_t i = 0; i < count; ++i, dst += 6 * width) {
        uint32_t n = entries[i].base;
        if (width == 2) {
            uint16_t face[] = {n, n+1, n+2, n+2, n+3, n};
            memcpy(dst, face, sizeof face);
        } else {
            uint32_t face[] = {n, n+1, n+2, n+2, n+3, n};
            memcpy(dst, face, sizeof face);
        }
    }
    if (entries != local) free(entries);
    return JNI_TRUE;
}
