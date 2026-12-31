#define HOMELAB_GEOMETRY_TEST 1
#include "../../Sources/Rendering/MetalGeometry.inc"
#include "../../Sources/Runtime/GeometryWorkers.h"
#include <stdio.h>

// Nonzero, nonmonotonic offsets and patterned gaps model a BufferBuilder
// that already contains vertex ranges emitted by other mod renderers.
enum { Bytes = 8192, StateCount = 256, DataCount = 1024 };
static int compare(const int *jobs, int count, const float *state, const int *data,
                   int dataCount, int round) {
    uint32_t cpu[Bytes/4], gpu[Bytes/4];
    for (int i = 0; i < Bytes/4; ++i)
        cpu[i] = gpu[i] = 0x723c1200u ^ (uint32_t)(round * 10000 + i);
    for (int k = 0; k < count; ++k) {
        const int *job = jobs + k * 8;
        for (int i = 0; i < job[2]; ++i) geoVertex(job, state, data, cpu, i);
    }
    if (!homelabComputeGeometry(jobs, count, state, StateCount, data, dataCount, gpu, Bytes, NULL, 0)) {
        fprintf(stderr, "Metal dispatch failed on round %d\n", round);
        return 1;
    }
    for (int i = 0; i < Bytes/4; ++i) {
        if (gpu[i] == cpu[i]) continue;
        fprintf(stderr, "Round %d byte %d expected %08x got %08x\n", round, 4*i, cpu[i], gpu[i]);
        return 1;
    }
    if (count==4 && (round==0 || round==1 || round==36)) {
        // Clear the staged copy so an accidental choice of the ordinary
        // vertex source cannot produce a false match.
        int mixed[32], staged[DataCount];
        int *pool = homelabGeometryAllocate(sizeof(staged));
        if (!pool) return 30;
        memcpy(pool,data,sizeof(staged));
        memcpy(staged,data,sizeof(staged));
        memset(staged+200,0,(DataCount-200)*4);
        memcpy(mixed,jobs,sizeof(mixed));
        mixed[4] |= INT32_MIN;
        mixed[28] |= INT32_MIN;
        for (int i=0; i<Bytes/4; ++i) gpu[i]=0x723c1200u ^ (uint32_t)(round*10000+i);
        if (!homelabComputeGeometry(mixed,count,state,StateCount,staged,DataCount,gpu,Bytes,pool,DataCount)
                || memcmp(cpu,gpu,Bytes)) return 31;
        if (!homelabGeometryRelease(pool)) return 32;
        puts("PASS Metal resident machine and animal data with streamed items and glyphs");
    }
    // Exercise JNI-style subranges of one allocation and a nonzero
    // output base. Preserve both guard pages and interleaved mod vertices.
    if (round == 0 || round == 211 || round == 4) {
        enum { Span = Bytes + 512 };
        uint8_t *base = homelabGeometryAllocate(Span);
        uint8_t *input = homelabGeometryAllocate(6144);
        if (!base || !input) return 20;
        memset(base, 0xda, Span);
        uint32_t *draw = (uint32_t *)(base + 256);
        for (int i = 0; i < Bytes/4; ++i)
            draw[i] = 0x723c1200u ^ (uint32_t)(round * 10000 + i);
        memcpy(input, jobs, count * 32);
        memcpy(input + 256, state, StateCount * 4);
        if (dataCount) memcpy(input + 1280, data, dataCount * 4);
        NSUInteger offset = 0;
        if (!geometryRange(draw, Bytes, &offset) || offset != 256 ||
            geometryRange(base + 4, Bytes, &offset) ||
            geometryRange(draw, Bytes + 257, &offset) ||
            homelabGeometryRelease(draw)) return 21;
        if (!homelabComputeGeometry((int *)input, count, (float *)(input+256), StateCount,
            (int *)(input+1280), dataCount, draw, Bytes, NULL, 0) || memcmp(draw, cpu, Bytes)) return 22;
        for (int i=0; i<256; ++i)
            if (base[i] != 0xda || base[Bytes+256+i] != 0xda) return 23;
        if (!homelabGeometryRelease(base) || homelabGeometryRelease(base) ||
            !homelabGeometryRelease(input) || geometryUsed) return 24;
    }
    if (count == 4 && (jobs[7] & 64) && round <= 36) {
        int stride = (jobs[7] & ~64) / 4;
        for (int i=0; i<68; ++i) {
            int base = 4096/4 + i*stride;
            if (gpu[base+4] != GEO_BITS(.6875f) || gpu[base+5] != GEO_BITS(.1875f)) return 9;
        }
    }
    if (count == 2 && (gpu[2048/4] != GEO_BITS(3.f) || gpu[2048/4+3] != 0x80ff6655u
        || gpu[2048/4+4] != GEO_BITS(.125f) || gpu[2048/4+5] != GEO_BITS(.25f)
        || gpu[2048/4+6] != 0xe00090 || gpu[2048/4+7] != 0x8100
        || gpu[2048/4+15*8] != GEO_BITS(18.f))) return 10;
    // Independent spot checks catch shared CPU and shader layout mistakes.
    if (gpu[16/4] != GEO_BITS(4.5f) || gpu[16/4+3] != 0xff884422u ||
        gpu[16/4+6] != 0x00400050u) return 2;
    if (count == 4 && (gpu[512/4] != GEO_BITS(1.f) ||
        gpu[512/4+7] != 0x00e00070u || gpu[512/4+8] != 0x7f00u ||
        gpu[4096/4] != GEO_BITS(1.f) || gpu[4096/4+3] != 0xffffffffu)) return 3;
    if (count == 4 && gpu[512/4+4*9+3] != ((jobs[15]&1) ? 0x80090d55u : 0x808040ffu)) return 8;
    if (count == 4 && (gpu[1024/4+3] != 0xffcc8844 || gpu[1024/4+4] != GEO_BITS(.625f)
        || gpu[1024/4+5] != GEO_BITS(.3125f) || gpu[1024/4+6] != 7
        || gpu[1024/4+7] != 33 || gpu[1024/4+8] != 0x7f00)) return 6;
    return 0;
}

static int timeOrder(const void *a, const void *b) {
    uint64_t x = *(const uint64_t *)a, y = *(const uint64_t *)b;
    return (x>y)-(x<y);
}

// Include submission and readback because Iris consumes the result immediately.
static int replay(int count) {
    int total = 0;
    int *jobs = calloc(count*8, sizeof(int));
    float *s = calloc(count*37, sizeof(float));
    for (int i=0; i<count; ++i) {
        int n = 4*(1+(i*7)%31);
        int job[] = {0,total*36+i*4,n,i*37,total*9,-1,-1,36};
        memcpy(jobs+i*8,job,sizeof job);
        float *m = s + i*37;
        m[0]=m[5]=m[10]=m[15]=m[16]=m[20]=m[24]=1;
        m[12]=i;
        m[26]=m[31]=m[32]=m[33]=m[34]=m[35]=1;
        total += n;
    }
    int bytes = total*36 + count*4;
    int *data = calloc(total*9, sizeof(int));
    for (int i=0; i<total; i++) {
        data[i*9]=GEO_BITS(i*.125f);
        data[i*9+3]=-1;
        data[i*9+8]=0x7f00;
    }
    void *ref = malloc(bytes), *cpu = malloc(bytes), *gpu = malloc(bytes);
    memset(ref,0x5a,bytes);
    for (int i=0;i<count;++i)
        for (int v=0;v<jobs[8*i+2];v++) geoVertex(jobs+8*i,s,data,ref,v);
    GeometryWork work = {jobs,data,s,cpu,count,total,NULL};
    // Model a reusable JNI allocation with disjoint, aligned subranges.
    size_t stateAt = (count*32+255) & ~255;
    size_t dataAt = (stateAt+count*37*4+255) & ~(size_t)255;
    uint8_t *input = homelabGeometryAllocate(dataAt+total*36);
    void *shared = homelabGeometryAllocate(bytes);
    if (!input || !shared) return 25;
    memcpy(input,jobs,count*32);
    memcpy(input+stateAt,s,count*37*4);
    memcpy(input+dataAt,data,total*36);
    uint64_t times[3][15];
    for (int j=-3;j<15;j++) {
        memset(cpu,0x5a,bytes); memset(gpu,0x5a,bytes);
        memset(shared,0x5a,bytes);
        for (int k=0;k<3;k++) {
            int which = (j+k+3)%3;
            uint64_t start = clock_gettime_nsec_np(CLOCK_UPTIME_RAW);
            if (which == 2) {
                if (!homelabComputeGeometry((int *)input,count,(float *)(input+stateAt),count*37,
                        (int *)(input+dataAt),total*9,shared,bytes,NULL,0)) return 26;
            } else if (which == 1) {
                if (!homelabComputeGeometry(jobs,count,s,count*37,data,total*9,gpu,bytes,NULL,0)) return 11;
            } else geometryParallel(&work);
            if (j>=0) times[which][j] = clock_gettime_nsec_np(CLOCK_UPTIME_RAW)-start;
        }
        if (memcmp(cpu,ref,bytes) || memcmp(gpu,ref,bytes) || memcmp(shared,ref,bytes)) return 12;
    }
    if (!homelabGeometryRelease(input) || !homelabGeometryRelease(shared)) return 27;
    for (int i=0;i<3;i++) qsort(times[i],15,sizeof(uint64_t),timeOrder);
    printf("PASS %d vertices single/parallel/Metal match, median %zu slices %.3f ms staged Metal %.3f ms shared Metal %.3f ms\n",
        total,geometryLanes(total),times[0][7]/1e6,times[1][7]/1e6,times[2][7]/1e6);
    free(jobs); free(s); free(data); free(ref); free(cpu); free(gpu);
    return 0;
}

int main(void) {
    for (int count=321; count<=2568; count*=2) {
        int error = replay(count);
        if (error) return error;
    }
    float states[StateCount] = {0};
    int data[DataCount] = {0};
    int jobs[] = {
        0, 4096, 68, 5, 200, 0x00d00020, -1, 32,
        1, 512, 8, 180, 17, 0x00e00020, 0x00400030, 3,
        2, 16, 4, 212, 0, 0x00400050, (int)0xff884422, 0,
        3, 1024, 24, 80, 200, 33, 7, (int)0xffcc8844
    };
    for (int k = 0; k < 4; ++k) {
        float *m = states + jobs[8*k+3];
        m[1] = 1; m[4] = -1; m[10] = 1; m[15] = 1;
        m[12] = 3; m[13] = 2; m[14] = -1;
        if (k != 2) {
            m[17] = 1; m[19] = -1; m[24] = 1;
        }
    }
    states[80+25] = .375f; states[80+26] = .25f;
    states[80+27] = .5f; states[80+28] = .25f;
    float *m = states + 5;
    m[26] = 1; m[30] = -1;
    m[31] = m[32] = m[33] = m[34] = 1;
    m[35] = -1; m[36] = 2; m[37] = 4; m[38] = 64;
    float glyph[] = {2, 5, -1.5f, 3, .5f, -.5f, 0, 1, .25f, .75f};
    memcpy(states + 212 + 16, glyph, sizeof glyph);
    for (int k = 0; k < 2; ++k) {
        int *j = jobs + 8*k;
        for (int i = 0; i < j[2]; ++i) {
            int *v = data + j[4] + (k ? (i/4)*34 + (i%4)*8 : 9*i);
            v[0] = GEO_BITS((float)i); v[1] = GEO_BITS(2.f); v[2] = GEO_BITS(-1.f);
            v[3] = k ? (int)0xff113355 : -1;
            v[4] = GEO_BITS(.5f); v[5] = GEO_BITS(.25f);
            if (k) {
                v[6] = 0x00100070;
                v[7] = (i & 1) ? 0x8100 : 0;
                if (i % 4 == 3) {
                    v[8] = 127;
                    v[9] = i == 3 ? -1 : (int)0x808040ff;
                }
            } else {
                v[6] = 9; v[7] = 0x003000f0; v[8] = 127;
            }
        }
    }
    @autoreleasepool {
        for (int i = 0; i < 4; ++i) {
            jobs[7] = i & 1 ? 36 : 32;
            jobs[15] = i;
            int status = compare(jobs, 4, states, data, DataCount, i);
            if (status) return status;
        }
        m[39]=.375f; m[40]=.125f; m[41]=.5f; m[42]=.25f;
        m[43]=.0625f; m[44]=-.1875f;
        for (int stride=32; stride<=36; stride+=4) {
            jobs[7] = stride | 64;
            int code = compare(jobs, 4, states, data, DataCount, stride);
            if (code) return code;
        }
        // Non-binary fractions detect fast-math reordering in the Metal compiler.
        for (int frame = 0; frame < 12; ++frame) {
            jobs[7] = 64 | ((frame & 1) ? 36 : 32);
            m[39]=.423715f; m[40]=.631287f; m[41]=.379128f; m[42]=.217851f;
            m[43]=(frame-6)/127.f; m[44]=(frame-4)/31.f;
            for (int i=24; i<68; ++i) {
                data[200+9*i+4] = GEO_BITS((i-21)/71.f);
                data[200+9*i+5] = GEO_BITS((i-11)/89.f);
            }
            int code = compare(jobs, 4, states, data, DataCount, 100+frame);
            if (code) return code;
        }
        int mixed[] = {2,16,4,212,0,0x00400050,(int)0xff884422,0,
                       4,2048,16,240,900,0xe00090,(int)0x80ff6655,0x8100};
        states[240]=states[245]=states[250]=states[255]=1;
        states[252]=3;
        for (int i=0; i<16; i++) {
            data[900+5*i]=GEO_BITS((float)i);
            data[903+5*i]=GEO_BITS(.125f);
            data[904+5*i]=GEO_BITS(.25f);
        }
        int flow = compare(mixed,2,states,data,DataCount,211);
        if (flow) return flow;
        int status = compare(jobs + 16, 1, states, NULL, 0, 4);
        if (status) return status;
    }
    puts("PASS shared Metal inputs and outputs, bounds, ownership and interleaved guards");
    puts("PASS Metal vs CPU geometry: Create 32/36 with scrolling belts, item flags 0-3, glyphs, fluid tiles, cuboid atlas UVs and tint, 64-lane rollover, interleaved ranges and guards");
    return 0;
}
