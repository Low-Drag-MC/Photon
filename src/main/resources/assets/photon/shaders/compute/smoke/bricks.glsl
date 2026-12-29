#version 430
// What is in every block of four cells a side: the most of it, also around it, for looking at them to pass over the empty
// ones; how much of it burns, and how much smoke there is. A group reads one block, so that all of it reads the same place.
layout(local_size_x = 4, local_size_y = 4, local_size_z = 4) in;
#moj_import <photon:vfx/smoke_grid.glsl>
#define PS_PLAN_ACCESS
#moj_import <photon:vfx/smoke_plan.glsl>
#moj_import <photon:vfx/smoke_fire.glsl>

layout(binding = 48) uniform sampler3D ps_smoke;
layout(binding = 49) uniform sampler3D ps_flow;
layout(binding = 0, rgba16f) writeonly uniform image3D ps_bricks;
layout(binding = 1, r16f) writeonly uniform image3D ps_glow;

// the most heat and smoke, and the sums of fire and smoke, of the cells that each has looked at
shared vec4 ps_parts[64];

void main() {
    ivec3 brick = ivec3(gl_WorkGroupID), mine = ivec3(gl_LocalInvocationID);
    vec4 part = vec4(0.0);
    for (int z = mine.z; z < 6; z += 4) for (int y = mine.y; y < 6; y += 4) for (int x = mine.x; x < 6; x += 4) {
        ivec3 c = ps_clamped(brick * 4 + ivec3(x, y, z) - 1);
        vec2 here = vec2(texelFetch(ps_flow, c, 0).w, texelFetch(ps_smoke, c, 0).a);
        part.xy = max(part.xy, here);
        if (c / 4 == brick) part.zw += vec2(ps_fire(here.x, ps_hotAt), here.y);
    }
    ps_parts[gl_LocalInvocationIndex] = part;
    barrier();
    if (gl_LocalInvocationIndex != 0u) return;
    for (int i = 1; i < 64; i++) {
        part.xy = max(part.xy, ps_parts[i].xy);
        part.zw += ps_parts[i].zw;
    }
    float heat = part.x, smoke = part.y, most = max(smoke, heat);
    imageStore(ps_bricks, brick, vec4(most, part.zw / 64.0, 0.0));
    if (ps_anew != 0u) imageStore(ps_glow, brick, vec4(0.0));
    if (smoke > uintBitsToFloat(ps_mostSmoke)) atomicMax(ps_mostSmoke, floatBitsToUint(smoke));
    if (heat > uintBitsToFloat(ps_mostHeat)) atomicMax(ps_mostHeat, floatBitsToUint(heat));
    if (most <= PS_NOTHING) return;
    for (int i = 0; i < 3; i++) {
        if (brick[i] < ps_low[i]) atomicMin(ps_low[i], brick[i]);
        if (brick[i] > ps_high[i]) atomicMax(ps_high[i], brick[i]);
    }
}
