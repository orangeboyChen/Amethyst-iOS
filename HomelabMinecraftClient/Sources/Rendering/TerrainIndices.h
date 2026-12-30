#pragma once
#include <stdint.h>

// A region uses one compact vertex arena and a common uniform block.
// Preserve the exact triangle order, even for disjoint or repeated ranges.
static void terrainIndices(uint32_t *dst, const int32_t *counts, const int32_t *bases, int32_t draws) {
    for (int32_t i = 0; i < draws; ++i) {
        uint32_t v = bases[i];
        for (int32_t n = counts[i]; n > 0; n -= 6, v += 4) {
            dst[0] = v; dst[1] = v + 1; dst[2] = v + 2;
            dst[3] = v + 2; dst[4] = v + 3; dst[5] = v;
            dst += 6;
        }
    }
}
