#version 430
// How much more leaves each cell than comes in, which the pressure has to undo, and what it starts from: the one before.
layout(local_size_x = 4, local_size_y = 4, local_size_z = 4) in;
#moj_import <photon:vfx/smoke_grid.glsl>
#define PS_PLAN_ACCESS readonly
#moj_import <photon:vfx/smoke_plan.glsl>

layout(binding = 48) uniform sampler3D ps_flow;
layout(binding = 49) uniform sampler3D ps_solid;
layout(binding = 50) uniform sampler3D ps_addedHeat;
layout(binding = 51) uniform sampler3D ps_pressureBefore;
layout(binding = 0, rg16f) writeonly uniform image3D ps_divergence;
layout(binding = 1, r32f) writeonly uniform image3D ps_pressure;

bool isFree(ivec3 c) {
    return texelFetch(ps_solid, ps_clamped(c), 0).r == 0.0;
}

void main() {
    ivec3 c = ivec3(gl_GlobalInvocationID);
    if (ps_isOuter(c) || !isFree(c)) {
        imageStore(ps_divergence, c, vec4(0.0));
        imageStore(ps_pressure, c, vec4(0.0));
        return;
    }
    vec4 flow = texelFetch(ps_flow, c, 0);
    float sum = 0.0;
    // which neighbours it can push against: two bits an axis, and one that it is a cell at all
    int open = 64;
    for (int i = 0; i < 3; i++) {
        ivec3 e = ivec3(ps_axis(i));
        sum += texelFetch(ps_flow, c + e, 0)[i] - flow[i];
        if (isFree(c + e)) open |= 1 << (i * 2);
        if (isFree(c - e)) open |= 2 << (i * 2);
    }
    if (ps_closed == 0) sum -= ps_expansion * ps_cell * max(texture(ps_addedHeat, (vec3(c) + 0.5) / ps_size).r, 0.0);
    imageStore(ps_divergence, c, vec4(sum, float(open), 0.0, 0.0));
    ivec3 before = c + ivec3(ps_shift);
    bool known = ps_anew == 0u && all(greaterThanEqual(before, ivec3(0))) && all(lessThan(before, ivec3(ps_size)));
    imageStore(ps_pressure, c, vec4(known ? texelFetch(ps_pressureBefore, before, 0).r * PS_KEPT_PRESSURE : 0.0));
}
