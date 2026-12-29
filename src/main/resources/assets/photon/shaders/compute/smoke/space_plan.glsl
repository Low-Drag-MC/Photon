#version 430
// Finds the space each particle has filled so far, and has its reach grow until there is as much of it as it asks for.
layout(local_size_x = 1) in;
#moj_import <photon:vfx/smoke_grid.glsl>
#define PS_PLAN_ACCESS readonly
#moj_import <photon:vfx/smoke_plan.glsl>
#define PS_SPACES_ACCESS
#moj_import <photon:vfx/smoke_spaces.glsl>

layout(std430, binding = 5) readonly buffer PS_Splats { uint pv_drawArguments[2]; uint ps_large; uint ps_fed; int ps_splats[]; };

const int NONE = -1;

float reachOf(PS_Space space) {
    float edge = 2.0 * ps_cell;
    // the least there can be, for the cells around it to be in reach
    float least = 2.5 * edge;
    float full = float(space.count) * edge * edge * edge / max(space.volume, 1e-3);
    float grows = clamp(2.0 - 2.0 * full, -1.0, 1.0) * space.speed * ps_whole;
    // where it ends at walls all around there is nowhere to go on to
    if (grows > 0.0 && space.count > 0u && float(space.least) / 256.0 > space.manner.y + 3.0 * edge * space.manner.z) grows = 0.0;
    return clamp(space.place.w + grows, least, 2.0 * length(ps_size) * ps_cell);
}

void main() {
    ivec3 size = ivec3(ps_size) / 2;
    int from = size.x * size.y * size.z * PS_SPLAT_WORDS + int(PS_MOST_LARGE) * PS_LARGE_WORDS;
    int asked = min(ps_splats[from], PS_MOST_SPACES);
    int at[PS_MOST_SPACES];
    bool kept[PS_MOST_SPACES];
    for (int i = 0; i < PS_MOST_SPACES; i++) kept[i] = false;
    for (int n = 0; n < asked; n++) {
        at[n] = NONE;
        uint key = uint(ps_splats[from + 1 + n * PS_SPACE_WORDS]);
        for (int i = 0; i < PS_MOST_SPACES && ps_anew == 0u; i++) if (ps_spaces[i].key == key) at[n] = i;
        if (at[n] != NONE) kept[at[n]] = true;
    }
    for (int i = 0; i < PS_MOST_SPACES; i++) if (!kept[i]) ps_spaces[i].key = 0u;
    for (int n = 0; n < asked; n++) {
        int to = from + 1 + n * PS_SPACE_WORDS;
        PS_Space space;
        space.place.w = 0.0;
        space.count = 0u;
        space.least = 0;
        if (at[n] != NONE) {
            space = ps_spaces[at[n]];
        } else {
            for (int i = 0; i < PS_MOST_SPACES && at[n] == NONE; i++) if (ps_spaces[i].key == 0u) at[n] = i;
            if (at[n] == NONE) return;
        }
        space.key = uint(ps_splats[to]);
        for (int i = 0; i < 3; i++) space.place[i] = intBitsToFloat(ps_splats[to + 1 + i]);
        for (int i = 0; i < 4; i++) space.color[i] = intBitsToFloat(ps_splats[to + 4 + i]);
        for (int i = 0; i < 4; i++) space.manner[i] = intBitsToFloat(ps_splats[to + 8 + i]);
        space.volume = intBitsToFloat(ps_splats[to + 12]);
        space.speed = intBitsToFloat(ps_splats[to + 13]);
        space.lasting = intBitsToFloat(ps_splats[to + 14]);
        space.place.w = reachOf(space);
        space.count = 0u;
        space.least = 0x7FFFFFFF;
        ps_spaces[at[n]] = space;
    }
}
