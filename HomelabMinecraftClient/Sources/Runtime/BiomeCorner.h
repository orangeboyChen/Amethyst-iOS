#pragma once

#include <stdint.h>
#include <float.h>

// Unsigned arithmetic preserves Java long wraparound. The signed right shift
// below is arithmetic on both Apple arm64 targets.
static inline uint64_t biomeStep(uint64_t value, uint64_t salt) {
    return value * (value * UINT64_C(6364136223846793005) + UINT64_C(1442695040888963407)) + salt;
}

static inline double biomeOffset(uint64_t value) {
    return (((value >> 24) & 1023) / 1024.0 - 0.5) * 0.9;
}

// The caller supplies block coordinates relative to the quart-cell center.
// Match Java's addition order and tie breaking, including at negative positions.
static inline int nearestBiomeCorner(uint64_t seed, int32_t x, int32_t y, int32_t z) {
#pragma clang fp contract(off)
    double best = DBL_MAX;
    int result = 0;
    for (int corner = 0; corner < 8; ++corner) {
        int sx = corner >> 2;
        int sy = (corner >> 1) & 1;
        int sz = corner & 1;
        int qx = (x >> 2) + sx;
        int qy = (y >> 2) + sy;
        int qz = (z >> 2) + sz;
        uint64_t value = seed;
        for (int pass = 0; pass < 2; ++pass) {
            value = biomeStep(value, qx);
            value = biomeStep(value, qy);
            value = biomeStep(value, qz);
        }
        double dx = (x & 3) * 0.25 - sx + biomeOffset(value);
        value = biomeStep(value, seed);
        double dy = (y & 3) * 0.25 - sy + biomeOffset(value);
        value = biomeStep(value, seed);
        double dz = (z & 3) * 0.25 - sz + biomeOffset(value);
        double distance = dz * dz + dy * dy + dx * dx;
        if (distance < best) {
            best = distance;
            result = corner;
        }
    }
    return result;
}
