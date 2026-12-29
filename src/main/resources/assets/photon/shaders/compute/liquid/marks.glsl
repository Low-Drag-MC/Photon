#version 430
// What is in the way: in w 0 for nothing, 1 for a wall, and from 2 on the number of a body, with the way out of it
// before that. The one out of a wall comes from what is around it: see normals.glsl.
layout(local_size_x = 4, local_size_y = 4, local_size_z = 4) in;
#moj_import <photon:vfx/liquid_grid.glsl>

layout(binding = 0, rgba16f) writeonly uniform image3D ps_marks;

void main() {
    ivec3 c = ivec3(gl_GlobalInvocationID);
    vec4 mark = vec4(0.0);
    vec3 at = vec3(c) + 0.5;
    if (ps_outside == PS_STAYS && ps_isOuter(c)) {
        mark.w = 1.0;
    } else {
        vec3 world = ps_worldOf(at);
        int body = ps_bodyAt(world);
        if (body >= 0) {
            mark.w = float(2 + body);
            for (int a = 0; a < 3; a++) {
                vec3 off = vec3(0.0);
                off[a] = 0.5;
                mark[a] = ps_solidDistance(2 + body, ps_worldOf(at + off)) - ps_solidDistance(2 + body, ps_worldOf(at - off));
            }
            // halfway between two sides it is as far to both
            mark.xyz = dot(mark.xyz, mark.xyz) > 1e-6 ? normalize(mark.xyz) : vec3(1.0, 0.0, 0.0);
        } else if (ps_isBlocked(world)) {
            mark.w = 1.0;
        }
    }
    imageStore(ps_marks, c, mark);
}
