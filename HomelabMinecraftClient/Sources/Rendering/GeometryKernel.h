// One descriptor per draw. Both Metal and the native fallback preserve the
// original BufferBuilder offsets, even for buffers containing other geometry.
#ifdef __METAL_VERSION__
#define GEO device
#define GEO_BITS(x) as_type<uint>(x)
#define GEO_FLOAT(x) as_type<float>(x)
#else
#include <stdint.h>
#include <math.h>
#include <string.h>
#define GEO
typedef uint32_t uint;
static inline uint GEO_BITS(float x) { uint y; memcpy(&y, &x, 4); return y; }
static inline float GEO_FLOAT(uint x) { float y; memcpy(&y, &x, 4); return y; }
#endif

static inline float geoClamp(float x, float lo, float hi) { return x < lo ? lo : (x > hi ? hi : x); }
static inline uint geoNorm(float n) { return ((uint)(int)(geoClamp(n,-1.f,1.f)*127.f)) & 255u; }
static inline float geoByte(uint v) { return (float)((int)((v & 255u) ^ 128u) - 128) / 127.f; }
static inline void geoVertex(GEO const int *job, GEO const float *states, GEO const int *data,
                             GEO uint *output, int i) {
    int kind = job[0], flags = job[7];
    int words = kind == 2 ? 7 : (kind == 4 || (kind == 0 && (flags & ~64) == 32) ? 8 : 9);
    GEO uint *dst = output + job[1]/4 + i*words;
    GEO const float *m = states + job[3];
    if (kind == 4) {
        // Tiled fluid: cached local XYZ/UV and one live normal per flat face.
        GEO const int *v = data + job[4] + i*5;
        float x = GEO_FLOAT(v[0]), y = GEO_FLOAT(v[1]), z = GEO_FLOAT(v[2]);
        for (int k = 0; k < 3; k++)
            dst[k] = GEO_BITS(m[k]*x + (m[k+4]*y + (m[k+8]*z + m[k+12])));
        dst[3] = job[6]; dst[4] = v[3]; dst[5] = v[4];
        dst[6] = job[5]; dst[7] = flags;
        return;
    }
    if (kind == 2) {
        bool bottom = i == 1 || i == 2;
        float x = m[i >= 2 ? 17 : 16] + m[bottom ? 21 : 20];
        float y = m[bottom ? 19 : 18];
        for (int k = 0; k < 3; k++)
            dst[k] = GEO_BITS(m[k]*x + (m[k+4]*y + m[k+12]));
        dst[3] = job[6];
        dst[4] = GEO_BITS(m[i >= 2 ? 23 : 22]);
        dst[5] = GEO_BITS(m[bottom ? 25 : 24]);
        dst[6] = job[5];
        return;
    }
    bool item = kind == 1, cube = kind == 3;
    GEO const int *base = data + (job[4] & 0x7fffffff);
    GEO const int *v = base + (item ? i/4*34 + (i%4)*8 : i*9);
    float x = GEO_FLOAT(v[0]), y = GEO_FLOAT(v[1]), z = GEO_FLOAT(v[2]);
    for (int k = 0; k < 3; k++)
        dst[k] = GEO_BITS(m[k]*x + (m[k+4]*y + (m[k+8]*z + m[k+12])));
    uint n = v[item ? 7 : 8];
    if (item && n == 0) n = base[i/4*34 + 32];
    float nx = geoByte(n), ny = geoByte(n >> 8), nz = geoByte(n >> 16);
    float a = m[16]*nx + m[19]*ny + m[22]*nz;
    float b = m[17]*nx + m[20]*ny + m[23]*nz;
    float c = m[18]*nx + m[21]*ny + m[24]*nz;
    uint color = v[3];
    if (item || cube) {
        if (cube) color = (uint)flags;
        else {
            uint tint = base[i/4*34 + 33];
            if (!(flags & 1)) color = tint;
            else if (tint != 0xffffffffu) {
                // Match Sodium ColorMixer.mulComponentWise, including alpha.
                uint channels = 0;
                for (int k=0; k<32; k+=8) {
                    uint product = ((color>>k)&255u) * ((tint>>k)&255u);
                    channels |= ((product + 255u)>>8) << k;
                }
                color = channels;
            }
        }
        if (cube ? m[29] == 0 : !(flags & 2)) {
            float len = sqrt(a*a+b*b+c*c);
            if (len > 0) { a /= len; b /= len; c /= len; }
        }
    } else {
        bool unlit = false;
        for (int j = 0; j < (int)m[36] && m[37+j] <= i; j++) unlit = !unlit;
        float s = unlit ? m[26]*m[35] : m[25]*a + m[26]*b + m[27]*c;
        float f = unlit ? m[29]*m[35] : m[28]*a + m[29]*b + m[30]*c;
        float diffuse = geoClamp(.4f + .6f*((s>0?s:0.f)+(f>0?f:0.f)),0.f,1.f);
        uint tinted = 0;
        for (int k = 0; k < 4; k++) {
            float value = (float)((color >> (k*8)) & 255u) / 255.f * m[31+k];
            tinted |= (uint)(geoClamp(value*(k==3?1.f:diffuse)*255.f,0.f,255.f)) << (k*8);
        }
        color = tinted;
    }
    dst[3] = color; dst[4] = v[4]; dst[5] = v[5];
    if (kind == 0 && (flags & 64)) {
        // Match Catnip's shiftUVScrolling evaluation order. Combining the
        // offsets first can move UVs across a nearest-neighbor texel edge.
        GEO const float *uv = m + 37 + (int)m[36];
        dst[4] = GEO_BITS(((GEO_FLOAT(v[4]) - uv[0]) + uv[2]) + uv[4]);
        dst[5] = GEO_BITS(((GEO_FLOAT(v[5]) - uv[1]) + uv[3]) + uv[5]);
    } else if (cube) {
        dst[4] = GEO_BITS(m[25] + GEO_FLOAT(v[4])*m[27]);
        dst[5] = GEO_BITS(m[26] + GEO_FLOAT(v[5])*m[28]);
    }
    if (words == 9) dst[6] = item || cube || job[6] >= 0 ? job[6] : v[6];
    uint light = v[item ? 6 : 7], packed = job[5];
    if (item || job[5] >= 0) {
        uint mask = item ? 65535u : 65520u;
        uint l = light & mask, r = packed & mask;
        uint u = (light >> 16) & mask, w = (packed >> 16) & mask;
        light = (l>r ? l:r) | ((u>w ? u:w)<<16);
    }
    dst[words-2] = cube ? packed : light;
    dst[words-1] = geoNorm(a) | (geoNorm(b)<<8) | (geoNorm(c)<<16);
}
#ifdef __METAL_VERSION__
kernel void homelabGeometry(device const int *jobs [[buffer(0)]],
                             device const float *states [[buffer(1)]],
                             device const int *data [[buffer(2)]],
                             device uint *output [[buffer(3)]],
                             device const int *resident [[buffer(4)]],
                             uint group [[threadgroup_position_in_grid]],
                             uint lane [[thread_index_in_threadgroup]]) {
    device const int *job = jobs + group*8;
    for (int i = int(lane); i < job[2]; i += 64) geoVertex(job,states,job[4] < 0 ? resident : data,output,i);
}
#endif
#undef GEO
