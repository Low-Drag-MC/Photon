#version 430
// How the gas turns, for the next step to keep it turning: an axis as long as it turns fast, and how fast.
layout(local_size_x = 4, local_size_y = 4, local_size_z = 4) in;
#moj_import <photon:vfx/smoke_grid.glsl>

layout(binding = 48) uniform sampler3D ps_flow;
layout(binding = 0, rgba16f) writeonly uniform image3D ps_swirls;

void main() {
    ivec3 c = ivec3(gl_GlobalInvocationID);
    vec3 at = vec3(c) + 0.5;
    vec3 along[3];
    for (int i = 0; i < 3; i++) {
        along[i] = ps_velocityAt(ps_flow, at + ps_axis(i), ps_size) - ps_velocityAt(ps_flow, at - ps_axis(i), ps_size);
    }
    vec3 turn = vec3(along[1].z - along[2].y, along[2].x - along[0].z, along[0].y - along[1].x) / (2.0 * ps_cell);
    imageStore(ps_swirls, c, vec4(turn, length(turn)));
}
