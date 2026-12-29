#version 430
// Gives the outermost cells of what is in the way the way out, for walls and joints, and for all of them which of the cells next
// to them is their mirror image. Free cells next to such are marked by a -1.
layout(local_size_x = 4, local_size_y = 4, local_size_z = 4) in;
#moj_import <photon:vfx/liquid_grid.glsl>

layout(binding = 48) uniform sampler3D ps_marks;
layout(binding = 0, rgba16f) writeonly uniform image3D ps_solid;
layout(binding = 1, r8) writeonly uniform image3D ps_mirrors;

// beyond the edge it goes on as it is there, or the ground would slope up to it
bool ps_isFree(ivec3 c) {
    return texelFetch(ps_marks, clamp(c, ivec3(0), ivec3(ps_size) - 1), 0).w < 0.5;
}

bool ps_isThere(ivec3 c) {
    return all(greaterThanEqual(c, ivec3(0))) && all(lessThan(c, ivec3(ps_size)));
}

void main() {
    ivec3 c = ivec3(gl_GlobalInvocationID);
    if (any(greaterThanEqual(c, ivec3(ps_size)))) return;
    vec4 mark = texelFetch(ps_marks, c, 0);
    bool solid = mark.w > 0.5;
    vec3 out_ = vec3(0.0);
    int free = 0;
    for (int i = 0; i < 27; i++) {
        ivec3 off = ps_offset(i);
        if (!ps_isFree(c + off)) continue;
        free++;
        out_ += vec3(off);
    }
    int mirror = PS_NO_MIRROR;
    if (!solid) {
        if (free < 27) mark.w = -1.0;
    } else if (free > 0) {
        // the way out of a limb may lead into the next one
        if (mark.w < 1.5 || !ps_isFree(c + ivec3(round(mark.xyz)))) mark.xyz = dot(out_, out_) > 0.5 ? normalize(out_) : vec3(0.0);
        float best = 0.1;
        for (int i = 0; i < 27; i++) {
            ivec3 off = ps_offset(i);
            float along = dot(vec3(off), mark.xyz) / length(vec3(off) + 1e-6);
            if (along > best && ps_isThere(c + off) && ps_isFree(c + off)) {
                best = along;
                mirror = i;
            }
        }
        // in a corner it is seen in one mirror after the other
        ivec3 to = ps_offset(mirror);
        bool corner = dot(to, to) > 1;
        for (int a = 0; a < 3; a++) if (to[a] != 0) {
            ivec3 side = ivec3(0);
            side[a] = to[a];
            if (ps_isFree(c + side)) corner = false;
        }
        if (corner) mirror += PS_CORNER;
    }
    imageStore(ps_solid, c, mark);
    imageStore(ps_mirrors, c, vec4(float(mirror) / 255.0));
}
