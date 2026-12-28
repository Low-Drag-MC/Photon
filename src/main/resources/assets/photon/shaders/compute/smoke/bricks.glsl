#version 430
// What is in every block of four cells a side: the most of it, also around it, for looking at them to pass over the empty
// ones; how much of it burns, and how much smoke there is.
layout(local_size_x = 4, local_size_y = 4, local_size_z = 4) in;
#moj_import <photon:vfx/smoke_grid.glsl>
#define PS_PLAN_ACCESS
#moj_import <photon:vfx/smoke_plan.glsl>
#moj_import <photon:vfx/smoke_fire.glsl>

layout(binding = 48) uniform sampler3D ps_smoke;
layout(binding = 49) uniform sampler3D ps_flow;
layout(binding = 0, rgba16f) writeonly uniform image3D ps_bricks;
layout(binding = 1, r16f) writeonly uniform image3D ps_glow;

void main() {
    ivec3 brick = ivec3(gl_GlobalInvocationID);
    if (any(greaterThanEqual(brick, ivec3(ps_size) / 4))) return;
    float smoke = 0.0, heat = 0.0;
    vec2 all = vec2(0.0);
    for (int z = -1; z < 5; z++) for (int y = -1; y < 5; y++) for (int x = -1; x < 5; x++) {
        ivec3 c = ps_clamped(brick * 4 + ivec3(x, y, z));
        vec2 here = vec2(texelFetch(ps_flow, c, 0).w, texelFetch(ps_smoke, c, 0).a);
        heat = max(heat, here.x);
        smoke = max(smoke, here.y);
        if (c / 4 == brick) all += vec2(ps_fire(here.x, ps_hotAt), here.y);
    }
    float most = max(smoke, heat);
    imageStore(ps_bricks, brick, vec4(most, all / 64.0, 0.0));
    if (ps_anew != 0u) imageStore(ps_glow, brick, vec4(0.0));
    if (smoke > uintBitsToFloat(ps_mostSmoke)) atomicMax(ps_mostSmoke, floatBitsToUint(smoke));
    if (heat > uintBitsToFloat(ps_mostHeat)) atomicMax(ps_mostHeat, floatBitsToUint(heat));
    if (most <= PS_NOTHING) return;
    for (int i = 0; i < 3; i++) {
        if (brick[i] < ps_low[i]) atomicMin(ps_low[i], brick[i]);
        if (brick[i] > ps_high[i]) atomicMax(ps_high[i], brick[i]);
    }
}
