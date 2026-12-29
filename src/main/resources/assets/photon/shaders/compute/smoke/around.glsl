#version 430
// The light of blocks and of the sky around the smoke, for every four cells a side: as bright as it gets close by, as what is
// inside of a wall is dark and would show on the smoke next to it.
layout(local_size_x = 4, local_size_y = 4, local_size_z = 4) in;
#moj_import <photon:vfx/smoke_grid.glsl>

layout(binding = 0, rg16f) writeonly uniform image3D ps_around;

void main() {
    ivec3 c = ivec3(gl_GlobalInvocationID);
    if (any(greaterThanEqual(c, imageSize(ps_around)))) return;
    vec3 at = (vec3(c) + 0.5) * 4.0;
    vec2 light = vec2(0.0);
    for (int i = 0; i < 7; i++) {
        vec3 there = i == 6 ? at : at + ps_axis(i >> 1) * (i % 2 == 0 ? 2.5 : -2.5);
        light = max(light, pd_lightAt((ps_toWorld * vec4(ps_corner + there * ps_cell, 1.0)).xyz, vec2(0.0)));
    }
    imageStore(ps_around, c, vec4(light / 15.0, 0.0, 0.0));
}
