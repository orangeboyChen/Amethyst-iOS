#pragma once
#include <simd/simd.h>
#include <math.h>
#include <stdbool.h>
#include <string.h>

// Conservative screen bounds for ordinary world-space draws.
// Coordinates are relative to the active world camera. Some global model
// renderers draw even when an entire part lies outside the current view.
static inline bool terrainHidden(const float *tiles, int w, int h, const float *matrices,
                                 float x, float y, float z, float radius) {
    if (!tiles || w <= 0 || h <= 0 || !(radius >= 1.25f && radius <= 35.f)) return false;
    simd_float4x4 projection, view;
    memcpy(&projection, matrices, sizeof projection);
    memcpy(&view, matrices + 16, sizeof view);
    simd_float4x4 clip = simd_mul(projection, view);
    float left = INFINITY, right = -INFINITY, bottom = INFINITY, top = -INFINITY, nearest = 1;
    bool behind = true, clipped = false;
    // Use the complete model bounds. Compact gears and stationary frames have
    // a 1.25 block margin. Larger renderers retain at least two blocks.
    // Keep a further two pixels for rounding.
    for (int i = 0; i < 8; i++) {
        simd_float4 p = simd_mul(clip, (simd_float4){x+(i&1?radius:-radius), y+(i&2?radius:-radius),
                                                   z+(i&4?radius:-radius), 1.f});
        if (!isfinite(p.w) || !isfinite(p.x) || !isfinite(p.y) || !isfinite(p.z)) return false;
        if (p.w >= -.1f) behind = false;
        if (p.w <= .1f) { clipped = true; continue; }
        p /= p.w;
        if (!isfinite(p.x) || !isfinite(p.y) || !isfinite(p.z) || p.z <= -1 || p.z >= 1) return false;
        float sx = (p.x+1)*(.5f*w), sy = (p.y+1)*(.5f*h);
        left = fminf(left, sx-2); right = fmaxf(right, sx+2);
        bottom = fminf(bottom, sy-2); top = fmaxf(top, sy+2);
        nearest = fminf(nearest, (p.z+1)*.5f);
    }
    if (behind) return true;
    if (clipped) return false;
    // Reject only if all eight padded corners lie beyond the same edge.
    if (left > w || right < 0 || bottom > h || top < 0) return true;
    int x0 = (int)fmaxf(0,left)/8, x1 = (int)fminf(w-1,right)/8;
    int y0 = (int)fmaxf(0,bottom)/8, y1 = (int)fminf(h-1,top)/8;
    for (int j=y0; j<=y1; j++)
        for (int i=x0; i<=x1; i++)
            if (!(tiles[j*((w+7)/8)+i] < nearest - .00002f)) return false;
    return true;
}
