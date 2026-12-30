#include <metal_stdlib>
using namespace metal;

struct ScreenVertex {
    float4 position [[position]];
    float2 uv;
};

// The shared GL target stores the bottom row at v=0. The top edge of
// the Metal triangle must sample v=1 to match the normal screen blit.
vertex ScreenVertex homelabVertex(uint id [[vertex_id]]) {
    float2 p = float2((id << 1) & 2, id & 2);
    return {float4(p * 2.0 - 1.0, 0.0, 1.0), p};
}

fragment half4 homelabPixel(ScreenVertex v [[stage_in]], texture2d<half> scene [[texture(0)]]) {
    constexpr sampler nearest(coord::normalized, address::clamp_to_edge, filter::nearest);
    return half4(scene.sample(nearest, v.uv).rgb, 1.0h);
}
#include "Terrain.metal"
#include "GeometryKernel.h"
