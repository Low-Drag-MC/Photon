#version 430
// How much of its reach is left where a gas gets to that fills the space around a particle, going on from cell to cell
// where no wall is. Nothing counts on what it was itself, so that it goes back where there is no way there any more.
layout(local_size_x = 4, local_size_y = 4, local_size_z = 4) in;
#moj_import <photon:vfx/smoke_grid.glsl>
#define PS_PLAN_ACCESS readonly
#moj_import <photon:vfx/smoke_plan.glsl>
#define PS_SPACES_ACCESS readonly
#moj_import <photon:vfx/smoke_spaces.glsl>

// what is left, for every two cells along each axis, and which of the spaces it is
layout(binding = 48) uniform sampler3D ps_reach;
layout(binding = 49) uniform sampler3D ps_solid;
layout(binding = 0, rg16f) writeonly uniform image3D ps_next;

const float WALL = -2.0, NONE = -1.0;

bool isOpen(ivec3 c) {
#ifdef PS_FIRST
    if (ps_isOuter(c * 2) || ps_isOuter(c * 2 + 1)) return false;
    int solid = 0;
    for (int n = 0; n < 8; n++) {
        int found = int(texelFetch(ps_solid, c * 2 + ivec3(n & 1, (n >> 1) & 1, n >> 2), 0).r * 255.0 + 0.5);
        // creatures are not in the way
        if (found > 0 && found < PS_FIRST_CREATURE) solid++;
    }
    return solid < 4;
#else
    return texelFetch(ps_reach, c, 0).r > WALL + 0.5;
#endif
}

vec2 left(ivec3 c, ivec3 size) {
    if (any(lessThan(c, ivec3(0))) || any(greaterThanEqual(c, size))) return vec2(NONE, 0.0);
    return texelFetch(ps_reach, c, 0).rg;
}

void main() {
    ivec3 c = ivec3(gl_GlobalInvocationID);
    ivec3 size = ivec3(ps_size) / 2;
    if (any(greaterThanEqual(c, size))) return;
    if (!isOpen(c)) {
        imageStore(ps_next, c, vec4(WALL, 0.0, 0.0, 0.0));
        return;
    }
    vec2 best = vec2(NONE, 0.0);
    ivec3 from = c;
#ifdef PS_FIRST
    from += ivec3(round(ps_shift * 0.5));
    if (ps_anew == 0u && ps_moves == 0) {
#else
    {
#endif
        // the better side of each axis
        vec2 sides[3];
        for (int i = 0; i < 3; i++) {
            ivec3 by = ivec3(ps_axis(i));
            vec2 a = left(from - by, size), b = left(from + by, size);
            sides[i] = a.r > b.r ? a : b;
            if (sides[i].r > best.r) best = sides[i];
        }
        if (best.r > 0.0) {
            // as far from the sides as makes the slope of what is left 1: that comes out round, not as steps
            float harder = ps_spaces[int(best.g + 0.5)].manner.z;
            float a = 0.0, b = 0.0, s = -1.0, found = NONE;
            bool used[3] = bool[3](false, false, false);
            for (int turn = 0; turn < 3; turn++) {
                int next = -1;
                for (int i = 0; i < 3; i++) if (!used[i] && sides[i].r > 0.0 && (next < 0 || sides[i].r > sides[next].r)) next = i;
                if (next < 0 || sides[next].r <= found) break;
                used[next] = true;
                float way = 2.0 * ps_cell * (1.0 + (harder - 1.0) * abs(ps_up[next]));
                float weight = 1.0 / (way * way);
                a += weight;
                b += weight * sides[next].r;
                s += weight * sides[next].r * sides[next].r;
                found = (b - sqrt(max(b * b - a * s, 0.0))) / a;
            }
            best.r = found > 0.0 ? found : NONE;
        }
    }
    for (int i = 0; i < PS_MOST_SPACES; i++) {
        if (ps_spaces[i].key == 0u) continue;
        vec3 off = vec3(c * 2 + 1) - ps_spaces[i].place.xyz;
        if (any(greaterThan(abs(off), vec3(3.5)))) continue;
        float found = ps_spaces[i].place.w - ps_cell * length(off * (1.0 + (ps_spaces[i].manner.z - 1.0) * abs(ps_up)));
        if (found > best.r) best = vec2(found, i);
    }
    imageStore(ps_next, c, vec4(best, 0.0, 0.0));
}
