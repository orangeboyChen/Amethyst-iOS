#import <Foundation/Foundation.h>
#import <Metal/Metal.h>
#include <dispatch/dispatch.h>
#include <stdatomic.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdlib.h>
#include <pthread.h>
#include <string.h>

// This queue owns only the standalone geometry buffers. No EGL context,
// presentation fence or main-thread work is required for a compute batch.
static id<MTLCommandQueue> geometryQueue;
static id<MTLComputePipelineState> geometryPipeline;
static id<MTLBuffer> geometryBuffers[4];

static void prepareGeometry(void) {
    static dispatch_once_t once;
    dispatch_once(&once, ^{
#if HOMELAB_GEOMETRY_TEST
        const char *path = getenv("HOMELAB_METALLIB");
        if (!path || !*path) return;
        NSURL *url = [NSURL fileURLWithPath:[NSString stringWithUTF8String:path]];
#else
        NSURL *url = [NSBundle.mainBundle URLForResource:@"Present" withExtension:@"metallib"];
#endif
        id<MTLDevice> device = MTLCreateSystemDefaultDevice();
        if (!url || !device) return;
        id<MTLLibrary> library = [device newLibraryWithURL:url error:NULL];
        id<MTLFunction> kernel = [library newFunctionWithName:@"homelabGeometry"];
        if (!kernel) return;
        id<MTLComputePipelineState> pipeline =
            [device newComputePipelineStateWithFunction:kernel error:NULL];
        if (pipeline.maxTotalThreadsPerThreadgroup < 64) return;
        geometryQueue = [device newCommandQueueWithMaxCommandBufferCount:1];
        geometryPipeline = pipeline;
    });
}

// The builder exclusively owns each allocation until resize/close. A strong
// local reference keeps a matching buffer alive through command completion.
enum { geometrySlots = 32, geometryLimit = 64 << 20 };
static id<MTLBuffer> geometryStorage[geometrySlots];
static size_t geometryUsed;
static pthread_mutex_t geometryLock = PTHREAD_MUTEX_INITIALIZER;

void *homelabGeometryAllocate(size_t bytes) {
    if (!bytes || bytes > (16 << 20)) return NULL;
    @autoreleasepool {
        prepareGeometry();
        if (!geometryQueue || !geometryPipeline) return NULL;
        id<MTLBuffer> buf = [geometryQueue.device newBufferWithLength:bytes
                                              options:MTLResourceStorageModeShared];
        if (!buf.contents) return NULL;
        void *result = NULL;
        pthread_mutex_lock(&geometryLock);
        if (geometryUsed <= geometryLimit - bytes) {
            for (unsigned i = 0; i < geometrySlots; ++i) {
                if (geometryStorage[i]) continue;
                geometryStorage[i] = buf;
                geometryUsed += bytes;
                result = buf.contents;
                break;
            }
        }
        pthread_mutex_unlock(&geometryLock);
        return result;
    }
}

bool homelabGeometryRelease(void *base) {
    if (!base) return false;
    bool found = false;
    pthread_mutex_lock(&geometryLock);
    for (unsigned i = 0; i < geometrySlots; ++i) {
        if (geometryStorage[i].contents != base) continue;
        geometryUsed -= geometryStorage[i].length;
        geometryStorage[i] = nil;
        found = true;
        break;
    }
    pthread_mutex_unlock(&geometryLock);
    return found;
}

static id<MTLBuffer> geometryRange(const void *ptr, size_t bytes, NSUInteger *offset) {
    id<MTLBuffer> result = nil;
    pthread_mutex_lock(&geometryLock);
    for (unsigned i = 0; i < geometrySlots; ++i) {
        id<MTLBuffer> buf = geometryStorage[i];
        if (!buf || bytes > buf.length) continue;
        uintptr_t delta = (uintptr_t)ptr - (uintptr_t)buf.contents;
        // Conservative Metal binding alignment across simulator and device.
        if (delta > buf.length - bytes || delta % 256) continue;
        *offset = delta;
        result = buf;
        break;
    }
    pthread_mutex_unlock(&geometryLock);
    return result;
}

static bool runGeometry(const int32_t *jobs, int count, const float *states, int stateCount,
                        const int32_t *data, int dataCount, void *output, int byteCount,
                            const int32_t *resident, int residentWords) {
    prepareGeometry();
    if (!geometryQueue || !geometryPipeline) return false;

    // Grow by powers of two to avoid allocating on small changes in batch
    // size. Slot 2 must be bound even when no job reads additional data.
    const size_t sizes[] = { (size_t)count * 8 * sizeof(*jobs), (size_t)stateCount * sizeof(*states),
                             (size_t)dataCount * sizeof(*data), (size_t)byteCount };
    const void *sources[] = { jobs, states, data, output };
    id<MTLBuffer> buffers[4];
    NSUInteger offsets[4] = {0};
    unsigned shared = 0;
    for (unsigned i = 0; i < 4; ++i) {
        buffers[i] = geometryRange(sources[i], sizes[i], &offsets[i]);
        if (buffers[i]) {
            shared |= 1u << i;
            continue;
        }
        if (!geometryBuffers[i] || geometryBuffers[i].length < sizes[i]) {
            size_t capacity = 4096;
            while (capacity < sizes[i]) capacity *= 2;
            id<MTLBuffer> buffer = [geometryQueue.device newBufferWithLength:capacity
                                                      options:MTLResourceStorageModeShared];
            if (!buffer) return false;
            geometryBuffers[i] = buffer;
        }
        buffers[i] = geometryBuffers[i];
        // The kernel never reads its output. Preserve interleaved vertices
        // in the caller's buffer by copying back only the written spans.
        if (i < 3 && sizes[i]) memcpy(geometryBuffers[i].contents, sources[i], sizes[i]);
    }

    // The arena is already shared. Bind a valid dummy input for batches
    // without resident templates. Never copy the whole arena per frame.
    NSUInteger templateOffset = offsets[2];
    id<MTLBuffer> templates = buffers[2];
    if (residentWords) {
        templates = geometryRange(resident, (size_t)residentWords * sizeof(int32_t), &templateOffset);
        if (!templates) return false;
    }
    id<MTLCommandBuffer> commands = [geometryQueue commandBuffer];
    id<MTLComputeCommandEncoder> encoder = [commands computeCommandEncoder];
    if (!encoder) return false;
    [encoder setComputePipelineState:geometryPipeline];
    for (unsigned i = 0; i < 4; ++i)
        [encoder setBuffer:buffers[i] offset:offsets[i] atIndex:i];
    [encoder setBuffer:templates offset:templateOffset atIndex:4];
    [encoder dispatchThreadgroups:MTLSizeMake(count, 1, 1)
            threadsPerThreadgroup:MTLSizeMake(64, 1, 1)];
    [encoder endEncoding];
    [commands commit];
    [commands waitUntilCompleted];
    if (commands.status != MTLCommandBufferStatusCompleted) return false;
    if (!(shared & 8)) {
        static unsigned noted;
        if (shared && !noted++) fprintf(stderr, "[Geometry] staged output bytes=%d directInputs=%u\n",
            byteCount, shared);
    }
    if (shared & 8) {
        static unsigned reported;
        if (!(reported & 8) || (shared == 15 && reported != 15)) {
            fprintf(stderr, "[Geometry] Metal shared output bytes=%d directInputs=%u\n", byteCount, shared & 7);
            reported = shared;
        }
        return true;
    }
    const uint8_t *src = geometryBuffers[3].contents;
    uint8_t *dst = output;
    // JNI already validated every descriptor. Merge adjacent draws for
    // dense batches. Nonmonotonic offsets and gaps start independent spans.
    size_t begin = 0, end = 0;
    for (int i = 0; i < count; ++i) {
        const int32_t *job = jobs + i * 8;
        int stride = job[0] == 0 ? job[7] & 63 : job[0] == 2 ? 28 : job[0] == 4 ? 32 : 36;
        size_t offset = (size_t)job[1];
        if (offset != end) {
            if (end > begin) memcpy(dst + begin, src + begin, end - begin);
            begin = offset;
        }
        end = offset + (size_t)job[2] * stride;
    }
    if (end > begin) memcpy(dst + begin, src + begin, end - begin);
    return true;
}

// JNI validates job ranges and releases pinned arrays before calling us.
// Limit retained shared memory to 2 + 8 + 16 + 16 MiB. Outliers use the CPU.
bool homelabComputeGeometry(const int32_t *jobs, int count, const float *states, int stateCount,
                            const int32_t *data, int dataCount, void *output, int byteCount,
                            const int32_t *resident, int residentWords) {
    if (!jobs || count < 1 || count > 65536 || !states || stateCount < 1 || stateCount > (2 << 20)
        || dataCount < 0 || dataCount > (4 << 20) || (dataCount && !data)
        || residentWords < 0 || residentWords > (1<<20) || (residentWords && !resident)
        || !output || byteCount < 1 || byteCount > (16 << 20)) return false;
#if !HOMELAB_GEOMETRY_TEST
    if ([NSThread isMainThread]) return false;
#endif
    static atomic_flag busy = ATOMIC_FLAG_INIT;
    if (atomic_flag_test_and_set_explicit(&busy, memory_order_acquire)) return false;
    bool ok;
    @autoreleasepool {
        ok = runGeometry(jobs, count, states, stateCount, data, dataCount, output, byteCount, resident, residentWords);
    }
    atomic_flag_clear_explicit(&busy, memory_order_release);
    return ok;
}
