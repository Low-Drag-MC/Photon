#version 430
// How far inside of the edge of a space the gas is in every two cells along each axis, also in those next to a wall, and
// how much of it there is.
// What was taken out of it is a hole for a while, which closes from its sides on.
layout(local_size_x = 4, local_size_y = 4, local_size_z = 4) in;
#moj_import <photon:vfx/smoke_grid.glsl>
#define PS_PLAN_ACCESS readonly
#moj_import <photon:vfx/smoke_plan.glsl>
#define PS_SPACES_ACCESS
#moj_import <photon:vfx/smoke_spaces.glsl>

layout(binding = 48) uniform sampler3D ps_reach;
layout(binding = 49) uniform sampler3D ps_solid;
layout(binding = 50) uniform sampler3D ps_added;
layout(binding = 51) uniform sampler3D ps_holes;
layout(binding = 0, rgba16f) writeonly uniform image3D ps_filled;
layout(binding = 1, r16f) writeonly uniform image3D ps_nextHoles;

const float WALL = -2.0;

void main() {
    ivec3 c = ivec3(gl_GlobalInvocationID);
    ivec3 size = ivec3(ps_size) / 2;
    if (any(greaterThanEqual(c, size))) return;
    vec2 best = texelFetch(ps_reach, c, 0).rg;
    if (best.r <= WALL + 0.5) {
        // up to the wall in the ones that are partly in it, unless it is on this side
        for (int i = 0; i < 6; i++) {
            ivec3 by = ivec3(ps_axis(i >> 1)) * (i % 2 == 0 ? 1 : -1);
            ivec3 other = c + by;
            if (any(lessThan(other, ivec3(0))) || any(greaterThanEqual(other, size))) continue;
            vec2 there = texelFetch(ps_reach, other, 0).rg;
            if (there.r - 2.0 * ps_cell <= max(best.r, 0.0)) continue;
            int open = 0;
            for (int n = 0; n < 8; n++) {
                ivec3 corner = ivec3(n & 1, (n >> 1) & 1, n >> 2);
                if (dot(vec3(corner) * 2.0 - 1.0, vec3(by)) > 0.0 && texelFetch(ps_solid, c * 2 + corner, 0).r < 0.5 / 255.0) open++;
            }
            if (open > 1) best = vec2(there.r - 2.0 * ps_cell, there.g);
        }
    } else if (best.r > 0.0) {
        int of = int(best.g + 0.5);
        atomicAdd(ps_spaces[of].count, 1u);
        int left = int(best.r * 256.0);
        if (left < ps_spaces[of].least) atomicMin(ps_spaces[of].least, left);
    }
    if (best.r <= 0.0) {
        imageStore(ps_filled, c, vec4(0.0));
        imageStore(ps_nextHoles, c, vec4(0.0));
        return;
    }
    float hole = ps_anew != 0u || ps_moves != 0 ? 0.0 : texture(ps_holes, (vec3(c) + 0.5 + ps_shift * 0.5) / vec3(size)).r;
    hole += ps_whole * (texelFetch(ps_added, c, 0).g - PS_DEEPEST_HOLE / max(ps_spaces[int(best.g + 0.5)].lasting, 1e-3));
    hole = clamp(hole, 0.0, PS_DEEPEST_HOLE);
    imageStore(ps_nextHoles, c, vec4(hole));
    imageStore(ps_filled, c, vec4(best, hole, 0.0));
}
