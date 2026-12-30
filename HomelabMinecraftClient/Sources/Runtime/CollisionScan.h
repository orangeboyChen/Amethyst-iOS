#pragma once
#include <jni.h>
#include <string.h>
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


// Intersect live palette entries with a grounded 1/4-block item's footprint.
// Entries index ranges of six doubles (min XYZ, max XYZ) stored as raw bits.
// -1 delegates the entire sweep, 0 is clear here, 1 proves a flush contact.
static jint JNICALL collisionContact(JNIEnv *env, jclass cls, jlongArray raw, jint bits, jlongArray shapes,
        jint x, jint y, jint z, jint w, jint h, jint d, jdouble left, jdouble feet, jdouble back) {
    if (!raw || !shapes || bits < 4 || bits > 8 ||
        w < 3 || w > 4 || h < 3 || h > 4 || d < 3 || d > 4 ||
        x < 1-w || x > 15 || y < 1-h || y > 15 || z < 1-d || z > 15 ||
        !(left >= x+1 && left+.25 <= x+w-1 && feet >= y+1 && feet+.25 <= y+h-1 &&
          back >= z+1 && back+.25 <= z+d-1)) return -1;
    int per = 64/bits, length = (*env)->GetArrayLength(env,shapes);
    if (length < 2 || length > 24833 || (*env)->GetArrayLength(env,raw) != (4096+per-1)/per) return -1;
    const jlong *table = (*env)->GetLongArrayElements(env,shapes,NULL);
    if (!table) return -1;
    jint result = -1;
    int n = (table[0] > 0 && table[0] <= (1<<bits) && table[0] < length) ? (int)table[0] : 0;
    const jlong *words = (*env)->GetPrimitiveArrayCritical(env,raw,NULL);
    if (!words) goto releaseShapes;
    int hit = 0;
    for (int k=z<0?-z:0; k<d && z+k<16; k++) {
        for (int j=y<0?-y:0; j<h && y+j<16; j++) {
            for (int i=x<0?-x:0; i<w && x+i<16; i++) {
                int edges=(i==0 || i==w-1)+(j==0 || j==h-1)+(k==0 || k==d-1);
                if (edges==3) continue;
                int cell=((y+j)<<8)|((z+k)<<4)|(x+i);
                int id=((uint64_t)words[cell/per] >> (bits*(cell%per))) & ((1u<<bits)-1);
                if (id>=n) goto done;
                uint64_t header=table[id+1];
                if (!(header & (1u<<edges))) continue;
                unsigned count=(header>>8)&255u;
                uint64_t offset=header>>16;
                if (!count || count>64 || offset<=(unsigned)n || offset+6*count>(unsigned)length) goto done;
                for (unsigned a=0; a<count; ++a) {
                    double b[6];
                    memcpy(b, table+offset+6*a, sizeof b);
                    double x0=x+i+b[0], y0=y+j+b[1], z0=z+k+b[2];
                    double x1=x+i+b[3], y1=y+j+b[4], z1=z+k+b[5];
                    if (!(x0<x1 && y0<y1 && z0<z1 && b[0]>=-1 && b[1]>=-1 && b[2]>=-1 &&
                          b[3]<=2 && b[4]<=2 && b[5]<=2)) goto done;
                    if (x0>=left+.25 || x1<=left || z0>=back+.25 || z1<=back) continue;
                    if (y1>feet && y0<feet+.25) goto done;
                    if (y1==feet && x0<left+.25-1e-7 && x1>left+1e-7 &&
                        z0<back+.25-1e-7 && z1>back+1e-7) hit=1;
                }
            }
        }
    }
    result=hit;
done:
    (*env)->ReleasePrimitiveArrayCritical(env,raw,(void *)words,JNI_ABORT);
releaseShapes:
    (*env)->ReleaseLongArrayElements(env,shapes,(jlong *)table,JNI_ABORT);
    return result;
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
