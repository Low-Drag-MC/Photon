#version 430
// The gas carries itself along: every value comes from where it was a step ago.
layout(local_size_x = 4, local_size_y = 4, local_size_z = 4) in;
#moj_import <photon:vfx/smoke_grid.glsl>
#define PS_PLAN_ACCESS readonly
#moj_import <photon:vfx/smoke_plan.glsl>

layout(binding = 48) uniform sampler3D ps_flow;
layout(binding = 49) uniform sampler3D ps_smoke;
layout(binding = 0, rgba16f) writeonly uniform image3D ps_movedFlow;
layout(binding = 1, rgba16f) writeonly uniform image3D ps_movedSmoke;

void main() {
    ivec3 c = ivec3(gl_GlobalInvocationID);
    if (ps_isAnew()) {
        imageStore(ps_movedFlow, c, vec4(0.0));
        imageStore(ps_movedSmoke, c, vec4(0.0));
        return;
    }
    float cells = ps_step / ps_cell;
    vec4 flow;
    for (int i = 0; i < 3; i++) {
        vec3 at = vec3(c) + 0.5 - 0.5 * ps_axis(i) + ps_shift;
        vec3 from = at - ps_velocityAt(ps_flow, at - ps_velocityAt(ps_flow, at, ps_size) * (0.5 * cells), ps_size) * cells;
        flow[i] = texture(ps_flow, (from + 0.5 * ps_axis(i)) / ps_size)[i];
    }
    vec3 at = vec3(c) + 0.5 + ps_shift;
    vec3 halfway = at - ps_velocityAt(ps_flow, at, ps_size) * (0.5 * cells);
    vec3 from = (at - ps_velocityAt(ps_flow, halfway, ps_size) * cells) / ps_size;
    flow.w = texture(ps_flow, from).w;
    imageStore(ps_movedFlow, c, flow);
    imageStore(ps_movedSmoke, c, texture(ps_smoke, from));
}
