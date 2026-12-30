#pragma once
#include <jni.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>

// Each invocation covers the intersection of one live section with the
// padded Cursor3D. Preserve the original X, Y, Z iteration order across
// section boundaries. Never produce a decision for an unknown palette ID.
static jint scanBlocks(JNIEnv *env, jlongArray raw, jint bits, jbyteArray flags,
                                  jint x, jint y, jint z, jint w, jint h, jint d, jint start, int floor) {
    if (!raw || !flags || bits < 4 || bits > 8 || w < 3 || w > 8 || h < 3 || h > 8 ||
        d < 3 || d > 8 || start < 0 || start > w*h*d || x < 1-w || x > 15 ||
        y < 1-h || y > 15 || z < 1-d || z > 15) return -1;
    int per = 64 / bits, n = (*env)->GetArrayLength(env, flags);
    if (n < 1 || n > (1<<bits) || (*env)->GetArrayLength(env, raw) != (4096+per-1)/per) return -1;
    jbyte table[256];
    (*env)->GetByteArrayRegion(env, flags, 0, n, table);
    if ((*env)->ExceptionCheck(env)) return -1;
    const jlong *words = (*env)->GetPrimitiveArrayCritical(env, raw, NULL);
    if (!words) return -1;
    int first = w*h*d;
    for (int k = z < 0 ? -z : 0; k < d && z+k < 16; k++) {
        for (int j = y < 0 ? -y : 0; j < h && y+j < 16; j++) {
            int row = (k*h+j)*w;
            if (row+w <= start) continue;
            int edges = (k == 0 || k == d-1) + (j == 0 || j == h-1);
            for (int i = x < 0 ? -x : 0; i < w && x+i < 16; i++) {
                if (row+i < start) continue;
                int faces = edges + (i == 0 || i == w-1);
                if (faces == 3) continue;
                int index = ((y+j)<<8) | ((z+k)<<4) | (x+i);
                unsigned id = ((uint64_t)words[index/per] >> (bits*(index%per))) & ((1u<<bits)-1);
                if (id >= n) { first = -1; goto done; }
                if (floor && faces == 0 && j == 1) {
                    // Every cell under the swept footprint must be a proven
                    // solid cube. Air in even one column invalidates the proof.
                    if (!(table[id] & 16)) { first = -1; goto done; }
                } else if (table[id] & (1<<faces)) { first = row+i; goto done; }
            }
        }
    }
done:
    (*env)->ReleasePrimitiveArrayCritical(env, raw, (void *)words, JNI_ABORT);
    return first;
}

static jint JNICALL collisionFirst(JNIEnv *env, jclass cls, jlongArray raw, jint bits, jbyteArray flags,
                                  jint x, jint y, jint z, jint w, jint h, jint d, jint start) {
    return scanBlocks(env,raw,bits,flags,x,y,z,w,h,d,start,0);
}

// Check just this section's intersection. The caller verifies every touched
// section, including both sides of vertical boundaries, before using a hit.
static jboolean JNICALL collisionFloor(JNIEnv *env, jclass cls, jlongArray raw, jint bits, jbyteArray flags,
                                       jint x, jint y, jint z, jint w, jint d) {
    if (w<3 || w>4 || d<3 || d>4) return JNI_FALSE;
    return scanBlocks(env,raw,bits,flags,x,y,z,w,4,d,0,1) == w*4*d;
}

// The fluid box is unpadded. All corners count, and the complete box must
// be in this section. Bit 3 means a fluid or a state we cannot prove dry.
static jboolean JNICALL collisionDry(JNIEnv *env, jclass cls, jlongArray raw, jint bits, jbyteArray flags,
                                     jint x, jint y, jint z, jint w, jint h, jint d) {
    if (!raw || !flags || bits < 4 || bits > 8 || w < 1 || w > 16 || h < 1 || h > 16 ||
        d < 1 || d > 16 || x < 0 || x > 16-w || y < 0 || y > 16-h || z < 0 || z > 16-d)
        return JNI_FALSE;
    int per = 64 / bits, n = (*env)->GetArrayLength(env, flags);
    if (n < 1 || n > (1 << bits) || (*env)->GetArrayLength(env, raw) != (4096+per-1)/per)
        return JNI_FALSE;
    jbyte table[256];
    (*env)->GetByteArrayRegion(env, flags, 0, n, table);
    if ((*env)->ExceptionCheck(env)) return JNI_FALSE;
    const jlong *words = (*env)->GetPrimitiveArrayCritical(env, raw, NULL);
    if (!words) return JNI_FALSE;
    jboolean dry = JNI_TRUE;
    unsigned mask = (1u << bits) - 1;
    for (int j = y; j < y+h; ++j) {
        for (int k = z; k < z+d; ++k) {
            int base = (j << 8) | (k << 4);
            for (int i = x; i < x+w; ++i) {
                int cell = base + i;
                unsigned id = ((uint64_t)words[cell/per] >> (bits * (cell%per))) & mask;
                if (id >= n || (table[id] & 8)) { dry = JNI_FALSE; goto done; }
            }
        }
    }
done:
    (*env)->ReleasePrimitiveArrayCritical(env, raw, (void *)words, JNI_ABORT);
    return dry;
}
