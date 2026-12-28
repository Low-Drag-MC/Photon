#version 430
// Where the gas cannot be: 0 for free, 1 for a wall, and from 2 on the number of the body in the way.
layout(local_size_x = 4, local_size_y = 4, local_size_z = 4) in;
#moj_import <photon:vfx/smoke_grid.glsl>

layout(binding = 0, r8) writeonly uniform image3D ps_solid;

void main() {
    ivec3 c = ivec3(gl_GlobalInvocationID);
    int solid = ps_closed;
    if (!ps_isOuter(c)) {
        vec3 world = (ps_toWorld * vec4(ps_corner + (vec3(c) + 0.5) * ps_cell, 1.0)).xyz;
        int body = ps_bodyAt(world);
        solid = body >= 0 ? 2 + body : int(ps_isBlocked(world));
    }
    imageStore(ps_solid, c, vec4(float(solid) / 255.0));
}
