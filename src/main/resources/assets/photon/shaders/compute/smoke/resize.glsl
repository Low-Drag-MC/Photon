#version 430
// Goes on with what was in a grid of other cells. The speeds sit in the middle of the faces they go through.
layout(local_size_x = 4, local_size_y = 4, local_size_z = 4) in;
#moj_import <photon:vfx/smoke_grid.glsl>

layout(binding = 48) uniform sampler3D ps_flowBefore;
layout(binding = 49) uniform sampler3D ps_smokeBefore;
layout(binding = 0, rgba16f) writeonly uniform image3D ps_flow;
layout(binding = 1, rgba16f) writeonly uniform image3D ps_smoke;
layout(binding = 2, rgba16f) writeonly uniform image3D ps_swirls;
layout(binding = 3, r32f) writeonly uniform image3D ps_pressure;

void main() {
    ivec3 c = ivec3(gl_GlobalInvocationID);
    vec3 size = vec3(textureSize(ps_flowBefore, 0));
    vec3 at = (vec3(c) + 0.5) * ps_ratio + ps_before;
    bool known = all(greaterThanEqual(at, vec3(0.0))) && all(lessThanEqual(at, size));
    vec4 flow = vec4(0.0);
    if (known) {
        for (int i = 0; i < 3; i++) {
            vec3 face = at - 0.5 * ps_ratio * ps_axis(i);
            flow[i] = texture(ps_flowBefore, (face + 0.5 * ps_axis(i)) / size)[i];
        }
        flow.w = texture(ps_flowBefore, at / size).w;
    }
    imageStore(ps_flow, c, flow);
    imageStore(ps_smoke, c, known ? texture(ps_smokeBefore, at / size) : vec4(0.0));
    imageStore(ps_swirls, c, vec4(0.0));
    imageStore(ps_pressure, c, vec4(0.0));
}
