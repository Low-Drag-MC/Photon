#version 430
// Decides whether the step has anything to do, and with it how many groups the kernels after this one get.
layout(local_size_x = 1) in;
#moj_import <photon:vfx/smoke_grid.glsl>
#define PS_PLAN_ACCESS
#moj_import <photon:vfx/smoke_plan.glsl>

layout(std430, binding = 5) readonly buffer PS_Splats { uint pv_drawArguments[2]; uint ps_large; uint ps_fed; };

uvec4 groups(vec3 cells) {
    return uvec4(ceil(cells / 4.0), 0u);
}

void main() {
    bool busy = ps_fresh != 0 || ps_fed != 0u || uintBitsToFloat(max(ps_mostSmoke, ps_mostHeat)) > PS_NOTHING;
    if (!busy) {
        for (int i = 0; i < 4; i++) ps_groups[i] = uvec4(0u);
        ps_idle = 1u;
        return;
    }
    ps_anew = ps_fresh != 0 ? 1u : ps_idle;
    ps_idle = 0u;
    ps_groups[0] = groups(ps_size);
    ps_groups[1] = groups(ps_size / 2.0);
    ps_groups[2] = groups(ps_size / 4.0);
    ps_groups[3] = groups(ps_size / vec3(2.0, 1.0, 1.0));
    ps_mostSmoke = 0u;
    ps_mostHeat = 0u;
    for (int i = 0; i < 3; i++) {
        ps_low[i] = 0x7FFFFFFF;
        ps_high[i] = -1;
    }
}
