#include <metal_stdlib>
using namespace metal;

// Input is the pinned Sodium compact chunk layout, five words plus an optional Veil normal.
struct TerrainState {
    float4x4 projection;
    float4x4 view;
    float4 origin;
    float4 fog;
    float4 range; // start, end, cylindrical, alpha test
    float4 shrink;
};

struct TerrainVertex {
    float4 position [[position]];
    float2 uv;
    float4 light;
    float distance;
    uint material [[flat]];
};

vertex TerrainVertex homelabTerrainVertex(uint id [[vertex_id]],
                                        device const uint *mesh [[buffer(0)]],
                                        constant TerrainState &s [[buffer(1)]],
                                        texture2d<float> lighting [[texture(0)]]) {
    // Merged indexed draws already supply absolute arena indices. Retain
    // local quad expansion for the bounded-cache fallback.
    constexpr uint order[6] = {0, 1, 2, 2, 3, 0};
    uint vertexIndex = s.shrink.w != 0 ? id : (id / 6) * 4 + order[id % 6];
    device const uint *v = mesh + vertexIndex * uint(s.shrink.z);
    uint3 shifts = uint3(0, 10, 20);
    uint3 coarse = (uint3(v[0]) >> shifts) & 1023u;
    uint3 fine = (uint3(v[1]) >> shifts) & 1023u;
    uint4 metadata = uint4(as_type<uchar4>(v[4]));
    uint3 section = (uint3(metadata.w) >> uint3(5, 0, 2)) & uint3(7, 3, 7);
    float3 offset = s.origin.xyz + float3(section) * 16.0f;
    float3 local = float3((coarse << 10) | fine) / 32768.0f - 8.0f;
    float3 pos = local + offset;
    float4 clip = s.projection * (s.view * float4(pos, 1));
    // ANGLE's shared offscreen images store GL's bottom row first.
    clip.y = -clip.y;
    clip.z = (clip.z + clip.w) * 0.5f;
    ushort2 encoded = as_type<ushort2>(v[3]);
    float2 uv = float2(encoded & ushort2(32767)) / 32768.0f;
    uv += select(-s.shrink.xy, s.shrink.xy, encoded >= ushort2(32768));
    constexpr sampler lightMap(address::clamp_to_edge, filter::linear);
    float4 color = float4(as_type<uchar4>(v[2])) / 255.0f;
    color *= lighting.sample(lightMap, float2(metadata.xy) / 256.0f, level(0));
    float distance = s.range.z == 1.0f ? max(length(pos.xz), abs(pos.y)) : length(pos);
    return {clip, uv, color, distance, metadata.z};
}

fragment float4 homelabTerrainPixel(TerrainVertex in [[stage_in]],
                                  constant TerrainState &s [[buffer(1)]],
                                  texture2d<float> blocks [[texture(0)]]) {
    constexpr sampler nearest(address::repeat, filter::nearest);
    float4 texel = blocks.sample(nearest, in.uv) * in.light;
    uint mode = (in.material >> 1) & 3u;
    float cutoff = mode == 3 ? 1.0f : (mode == 0 ? 0.0f : 0.1f);
    if (s.range.w != 0 && texel.a < cutoff) discard_fragment();
    float fade = in.distance <= s.range.x ? 0.0f :
        (in.distance >= s.range.y ? 1.0f : smoothstep(s.range.x, s.range.y, in.distance));
    return float4(mix(texel.rgb, s.fog.rgb, fade * s.fog.a), texel.a);
}

// ANGLE uses LEQUAL. Store the furthest depth in each tile so a single
// uncovered pixel keeps the candidate visible. Edge tiles are clipped.
kernel void homelabDepthTiles(depth2d<float, access::read> depth [[texture(0)]],
                              device float *tiles [[buffer(0)]],
                              uint2 tile [[thread_position_in_grid]]) {
    uint2 size(depth.get_width(), depth.get_height());
    uint2 origin = tile * 8u;
    if (any(origin >= size)) return;
    uint2 end = min(origin + 8u, size);
    float furthest = 0;
    for (uint y = origin.y; y < end.y; ++y)
        for (uint x = origin.x; x < end.x; ++x)
            furthest = max(furthest, depth.read(uint2(x,y)));
    tiles[tile.y*((size.x+7)/8)+tile.x] = furthest;
}
