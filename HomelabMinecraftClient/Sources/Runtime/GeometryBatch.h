#pragma once
#include <jni.h>
#include <stdbool.h>
#include <stdio.h>
#include <stdlib.h>
#include <time.h>
#include "GeometryWorkers.h"
#include <stdatomic.h>

static void *(*allocateGeometry)(size_t);
static bool (*releaseGeometry)(void *);

static jlong JNICALL geometryAllocate(JNIEnv *env, jclass cls, jint bytes) {
    if (!allocateGeometry || !releaseGeometry || bytes < 1) return 0;
    return (jlong)(uintptr_t)allocateGeometry((size_t)bytes);
}

static jboolean JNICALL geometryRelease(JNIEnv *env, jclass cls, jlong pointer) {
    return releaseGeometry && releaseGeometry((void *)(uintptr_t)pointer);
}

static bool (*computeGeometry)(const int32_t *, int, const float *, int,
                               const int32_t *, int, void *, int, const int32_t *, int);

// Process-lifetime, append-only storage shared by all geometry submissions.
// A negative vertex offset selects this table. No Java pointers survive JNI.
// Never evict a range while a BufferBuilder or Metal command can reference it.
// On exhaustion, new templates keep using ordinary per-batch data.
enum { templateCapacity = 1 << 20 };
static jint *geometryTemplates;
static atomic_int geometryTemplateWords;
static atomic_flag geometryPublishing = ATOMIC_FLAG_INIT;

static jint JNICALL geometryRetainTemplate(JNIEnv *env, jclass cls, jintArray vertices) {
    if (!vertices || !allocateGeometry) return 0;
    int size = (*env)->GetArrayLength(env, vertices);
    if (size < 36 || size % 36 || size > 65536*9 ||
        atomic_flag_test_and_set_explicit(&geometryPublishing, memory_order_acquire)) return 0;
    int start = atomic_load(&geometryTemplateWords), result = 0;
    if (!geometryTemplates) geometryTemplates = allocateGeometry(templateCapacity*sizeof(jint));
    if (geometryTemplates && start <= templateCapacity - size) {
        (*env)->GetIntArrayRegion(env, vertices, 0, size, geometryTemplates + start);
        if (!(*env)->ExceptionCheck(env)) {
            atomic_store(&geometryTemplateWords, start + size);
            result = INT32_MIN + start;
        }
    }
    atomic_flag_clear_explicit(&geometryPublishing, memory_order_release);
    return result;
}

// Column-major affine products in the order used by non-fused JOML.
// Work on the private submission copy, before either CPU or Metal reads it.
static inline void composeMachinePose(float *a, const float *b, unsigned mode) {
#pragma clang fp contract(off)
    if (mode == 1) {
        memcpy(a, b, 16 * sizeof(float));
    } else if (mode == 3) {
        memcpy(a, b, 12 * sizeof(float));
        for (int r=0; r<3; ++r) a[12+r] += b[12+r];
    } else if (mode == 4) {
        for (int r=0; r<3; ++r) {
            float x=a[r], y=a[4+r], z=a[8+r];
            for (int c=0; c<12; c+=4)
                a[c+r] = x*b[c] + (y*b[c+1] + z*b[c+2]);
            a[12+r] = x*b[12] + (y*b[13] + (z*b[14] + a[12+r]));
        }
    }
    // PoseStack normals may be independent of the model matrix. Even an
    // identity model requires the full normal product.
    for (int r=16; r<19; ++r) {
        float x=a[r], y=a[3+r], z=a[6+r];
        for (int c=0; c<9; c+=3)
            a[c+r] = x*b[16+c] + (y*b[17+c] + z*b[18+c]);
    }
}

// Apply a local rotation to both the model and its independent normal basis.
// The parent remains in the batch's private copy, never in shared Java memory.
static inline void rotatePair(float *m, int u, int v, float s, float c) {
#pragma clang fp contract(off)
    for (int i = 0; i < 3; ++i) {
        float a = m[4*u+i], b = m[4*v+i];
        m[4*u+i] = a*c + b*s;
        m[4*v+i] = b*c - a*s;
        a = m[16+3*u+i]; b = m[16+3*v+i];
        m[16+3*u+i] = a*c + b*s;
        m[16+3*v+i] = b*c - a*s;
    }
}

static inline float poseCos(float s, float angle) {
#pragma clang fp contract(off)
    float c = sqrtf(1.f - s*s);
    float a = angle + (float)M_PI_2;
    if (a < 0) a += (float)(2*M_PI);
    if (a >= (float)(2*M_PI)) a -= (float)(2*M_PI);
    return a >= (float)M_PI ? -c : c;
}

static inline void composePart(float *m) {
#pragma clang fp contract(off)
    const float *local = m + 30;
    for (int r=0; r<3; ++r)
        m[12+r] = m[r]*local[0] + (m[4+r]*local[1] + (m[8+r]*local[2] + m[12+r]));
    // Match Sodium's translate + ZYX rotation for a unit-scale leaf.
    for (int k=2; k>=0; --k) {
        float angle = local[3+k];
        if (angle == 0.f) continue;
        float s = (float)sin((double)angle);
        rotatePair(m, (k+1)%3, (k+2)%3, s, poseCos(s, angle));
    }
    m[29] -= 2;
}

static inline float spindleAngle(float time, float speed, float offset) {
#pragma clang fp contract(off)
    return fmodf(time * speed * 3.f / 10.f + offset, 360.f) / 180.f * (float)M_PI;
}

static inline void composeSpindle(float *m, unsigned axis, float angle) {
#pragma clang fp contract(off)
    // Flywheel rotates around block center using a unit-axis quaternion.
    float halfAngle = angle * .5f;
    float s = (float)sin((double)halfAngle), c = poseCos(s, halfAngle);
    float sine = 2.f*s*c, cosine = c*c - s*s;
    int u = (axis+1)%3, v = (axis+2)%3;
    float a = .5f - (.5f*cosine - .5f*sine);
    float b = .5f - (.5f*sine + .5f*cosine);
    for (int r=0; r<3; ++r) m[12+r] += m[4*u+r]*a + m[4*v+r]*b;
    rotatePair(m, u, v, sine, cosine);
}

// Only the render thread invokes this bridge. Copy Java arrays before
// submission so no JVM critical section spans a GPU wait.
static jboolean JNICALL geometryBatch(JNIEnv *env, jclass cls, jintArray commands, jint count,
                                      jfloatArray params, jint floats, jintArray vertices,
                                      jint words, jobject target) {
    if (!commands || !params || !vertices || !target || count < 1 || count > 4096 ||
        floats < 1 || floats > 262144 || words < 0 || words > 1048576 ||
        (*env)->GetArrayLength(env, commands) < 8 * count ||
        (*env)->GetArrayLength(env, params) < floats ||
        (*env)->GetArrayLength(env, vertices) < words) return JNI_FALSE;
    void *out = (*env)->GetDirectBufferAddress(env, target);
    jlong bytes = (*env)->GetDirectBufferCapacity(env, target);
    if (!out || (uintptr_t)out % 4 || bytes < 1 || bytes > INT32_MAX) return JNI_FALSE;
    static int metalThreshold;
    if (!metalThreshold) metalThreshold = getenv("HOMELAB_PREFER_GPU_BATCHES") ? 16384 : 98304;
    // Bind all three JNI destinations as aligned subranges of one shared
    // allocation. Never hold a pinned Java array while waiting for Metal.
    size_t stateOffset = ((size_t)count*32 + 255) & ~(size_t)255;
    size_t dataOffset = (stateOffset + (size_t)floats*4 + 255) & ~(size_t)255;
    size_t needed = dataOffset + (size_t)words*4 + 4;
    static uint8_t *shared, *cpu;
    static size_t sharedSize, cpuSize;
    uint8_t *scratch = NULL;
    if (computeGeometry && allocateGeometry && releaseGeometry && bytes >= metalThreshold*28) {
        if (sharedSize < needed) {
            size_t size = 4096;
            while (size < needed) size *= 2;
            uint8_t *next = allocateGeometry(size);
            if (next) {
                if (shared) releaseGeometry(shared);
                shared = next;
                sharedSize = size;
            }
        }
        if (sharedSize >= needed) scratch = shared;
    }
    if (!scratch) {
        if (cpuSize < needed) {
            void *next = realloc(cpu, needed);
            if (!next) return JNI_FALSE;
            cpu = next;
            cpuSize = needed;
        }
        scratch = cpu;
    }
    jint *jobs = (jint *)scratch;
    float *states = (float *)(scratch + stateOffset);
    jint *data = (jint *)(scratch + dataOffset);
    (*env)->GetIntArrayRegion(env, commands, 0, count*8, jobs);
    (*env)->GetFloatArrayRegion(env, params, 0, floats, states);
    if (words) (*env)->GetIntArrayRegion(env, vertices, 0, words, data);
    if ((*env)->ExceptionCheck(env)) return JNI_FALSE;
    int available = atomic_load(&geometryTemplateWords);
    const jint *resident = available ? geometryTemplates : NULL;
    int residentJobs = 0;
    enum { geometryKinds = 5 };
    int end = 0, mask = 0, total = 0, stateEnd = 0, parts = 0, spindles = 0;
    for (int i = 0; i < count; i++) {
        jint *job = jobs + 8*i;
        int kind = job[0], n = job[2], s = job[3], v = job[4], flags = job[7];
        if (kind < 0 || kind >= geometryKinds || n < 4 || n > 65536 || n%4 || s < 0 || s > floats ||
            job[1] < end || job[1]%4 || (kind == 2 && n != 4)) return JNI_FALSE;
        unsigned run = kind == 0 ? (unsigned)flags >> 16 : 0;
        unsigned mode = kind == 0 ? ((unsigned)flags & 0xffff) >> 7 : 0;
        if (run && (mode < 9 || run >= (unsigned)(count-i))) return JNI_FALSE;
        if (mode == 8 || mode > 11 || s < stateEnd) return JNI_FALSE;
        int stride = kind == 2 ? 28 : kind == 4 ? 32 : (kind == 0 ? (flags & 63) : 36);
        if (kind == 0 && stride != 32 && stride != 36) return JNI_FALSE;
        int limit = words;
        if (v < 0) {
            if ((kind != 0 && kind != 3) || !resident) return JNI_FALSE;
            limit = available;
            v &= INT32_MAX;
            if (v % 36) return JNI_FALSE;
            residentJobs++;
        }
        // State records are appended in draw order. Never allow a later
        // composition to overwrite a previously validated shade count.
        stateEnd = s + (kind == 0 ? 37 : kind == 1 ? 25 : kind == 2 ? 26 : kind == 4 ? 16 : 30);
        if (job[1] > bytes - n*stride || stateEnd > floats
                || v > limit - (kind == 2 ? 0 : kind == 1 ? n/4*34 : kind == 4 ? n*5 : n*9)) return JNI_FALSE;
        // One parent pose, up to 16 ordered bones. Modes 6/7 encode the
        // number of bones and cubes in the otherwise unused UV offsets.
        // Validate all spans before expanding or touching the output buffer.
        if (kind == 3 && (states[s+29] == 4.f || states[s+29] == 5.f ||
                          states[s+29] == 6.f || states[s+29] == 7.f)) {
            int compound = states[s+29] >= 6.f;
            float size = compound ? states[s+26] : n/24;
            if (n%24 || !(size >= 2 && size <= 16) || (int)size != size) return JNI_FALSE;
            int group = (int)size;
            if (group > count-i || s > floats-group*36) return JNI_FALSE;
            int spans[16], totalVertices = 0;
            for (int k=0; k<group; ++k) {
                float cubes = compound ? states[s+36*k+25] : 1.f;
                if (!(cubes >= 1 && cubes <= 8) || (int)cubes != cubes) return JNI_FALSE;
                spans[k] = 24*(int)cubes;
                totalVertices += spans[k];
            }
            if (totalVertices != n) return JNI_FALSE;
            if (compound) states[s+25] = states[s+26] = 0.f;
            states[s+29] -= compound ? 4.f : 2.f;
            job[2] = spans[0];
            int offset = spans[0];
            for (int k=1; k<group; ++k) {
                jint *child = job + k*8;
                memcpy(child, job, 8*sizeof(*job));
                child[1] += offset*36;
                child[2] = spans[k];
                child[3] += k*36;
                child[4] += offset*9;
                offset += spans[k];
                memcpy(states+child[3], states+s, 30*sizeof(*states));
            }
            n = job[2];
        }
        if (kind == 3 && (states[s+29] == 2.f || states[s+29] == 3.f)) {
            if (stateEnd > floats - 6) return JNI_FALSE;
            stateEnd += 6;
            for (int k=30; k<36; ++k)
                if (!isfinite(states[s+k]) || (k>=33 && fabsf(states[s+k]) > 6.284f)) return JNI_FALSE;
            composePart(states+s);
            parts++;
        }
        if (kind == 0) {
            float swaps = states[s+36];
            int extra = (flags & 64) ? 6 : 0;
            if (!(swaps >= 0 && swaps <= 128 && swaps <= floats-s-37-extra) ||
                swaps != (int)swaps) return JNI_FALSE;
            stateEnd += (int)swaps + extra;
            if (mode >= 9) {
                // Plain Create instances supply the animation clock, speed
                // and position-dependent offset. Keep Java float order.
                if (extra || stateEnd > floats-3) return JNI_FALSE;
                // Expand a contiguous run in scratch space, before any CPU
                // or GPU writes. A later child can never change its own span.
                if (run) {
                    int width = stateEnd+3-s, step = n*stride;
                    if (run > (unsigned)((floats-s)/width-1)
                            || run > (unsigned)((bytes-job[1])/step-1)) return JNI_FALSE;
                    for (unsigned k=1; k<=run; k++) {
                        jint *child = job + k*8;
                        int at = s + (int)k*width;
                        if (states[at+36] != swaps) return JNI_FALSE;
                        memcpy(child, job, 5*sizeof(*job));
                        child[1] += (int)k*step;
                        child[3] = at;
                        child[6] = job[6];
                        child[7] = flags & 0xffff;
                    }
                }
                const float *instance = states + stateEnd;
                float angle = spindleAngle(instance[0],instance[1],instance[2]);
                if (!isfinite(angle)) return JNI_FALSE;
                stateEnd += 3;
                spindles++;
                composeSpindle(states+s, mode-9, angle);
                job[7] &= 127;
            } else if (mode >= 5) {
                if (stateEnd >= floats || !isfinite(states[stateEnd]) ||
                    fabsf(states[stateEnd]) > 6.284f) return JNI_FALSE;
                spindles++;
                composeSpindle(states+s, mode-5, states[stateEnd++]);
                job[7] &= 127;
            } else if (mode) {
                int local = stateEnd;
                if (local > floats - 25) return JNI_FALSE;
                stateEnd = local + 25;
                composeMachinePose(states + s, states + local, mode);
                job[7] &= 127;
            }
        }
        end = job[1] + n*stride;
        mask |= 1 << kind;
        total += n;
    }
    // Tiny batches cost more to submit than to compute. Keep the same
    // packed formats and exact draw offsets in the compiled CPU fallback.
    static int profile = -1;
    if (profile == -1) {
        const char *setting = getenv("HOMELAB_PROFILE");
        profile = setting && !strcmp(setting, "1");
    }
    uint64_t start = profile ? clock_gettime_nsec_np(CLOCK_UPTIME_RAW) : 0;
    // Iris needs the resulting vertices back on the CPU immediately.
    // Parallel CPU slices beat a synchronous GPU round trip for 20k-82k vertices.
    // The separate GPU-resident terrain pass never takes this route.
    bool gpu = computeGeometry && total >= metalThreshold &&
        computeGeometry(jobs, count, states, floats, data, words, out, end, residentJobs ? resident : NULL, residentJobs ? available : 0);
    if (!gpu && total >= 8192) {
        GeometryWork work = {jobs, data, states, out, count, total, resident};
        geometryParallel(&work);
    } else if (!gpu) {
        for (int i = 0; i < count; i++) {
            const jint *job = jobs + 8*i;
            for (int v = 0; v < job[2]; v++) geoVertex(job, states, job[4] < 0 ? resident : data, out, v);
        }
    }
    static unsigned reported[2];
    if (mask & ~reported[gpu]) {
        fprintf(stderr, "[Geometry] %s machine=%d item=%d glyph=%d cube=%d fluid=%d jobs=%d vertices=%d\n",
            gpu ? "Metal" : "CPU", !!(mask&1), !!(mask&2), !!(mask&4), !!(mask&8), !!(mask&16), count, total);
        reported[gpu] |= mask;
    }
    if (profile) {
        static unsigned partCount, spindleCount;
        partCount += parts;
        spindleCount += spindles;
        static unsigned residentDraws;
        if (residentJobs) {
            unsigned before = residentDraws;
            residentDraws += residentJobs;
            if (before / 25000 != residentDraws / 25000 || !before)
                fprintf(stderr, "[Geometry] resident jobs=%u storedBytes=%d\n", residentDraws, available*4);
        }
        static uint64_t last, cost[2];
        static unsigned calls[2], counts[2][geometryKinds];
        uint64_t now = clock_gettime_nsec_np(CLOCK_UPTIME_RAW);
        cost[gpu] += now - start;
        calls[gpu]++;
        for (int i=0; i<count; i++) counts[gpu][jobs[i*8]] += jobs[i*8+2];
        if (!last) last = start;
        if (now - last >= 5000000000ULL) {
            for (int k=0; k<2; k++) {
                fprintf(stderr, "[GeoTrace] %s calls=%u ms=%.2f machine=%u item=%u glyph=%u cube=%u fluid=%u\n",
                        k ? "Metal" : "CPU", calls[k], cost[k]/1e6,
                        counts[k][0], counts[k][1], counts[k][2], counts[k][3], counts[k][4]);
                calls[k] = 0;
                cost[k] = 0;
                memset(counts[k], 0, sizeof counts[k]);
            }
            fprintf(stderr, "[GeoTrace] native parts=%u spindles=%u\n", partCount, spindleCount);
            partCount = spindleCount = 0;
            last = now;
        }
    }
    return JNI_TRUE;
}
