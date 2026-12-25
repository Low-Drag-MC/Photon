// What a shader pack's last steps turn a scene colour into, as a table (see ToneTable), and the test patches
// it is measured with (see TonePatches).

const int PATCH_SIZE = 4;
const int PATCH_COLUMNS = 37;
const int PATCH_COUNT = PATCH_COLUMNS * PATCH_COLUMNS;

const int TONE_LEVELS = 25;
const int TONE_GOALS = 33;
// where the packs' curves still have a slope: the last bit to full white takes values that make a screen glow
const float TONE_WHITE = 240.0 / 255.0;

// How many times as bright as white a colour is to be: as much as all three channels go beyond it. More light in one
// of them would not show as a brighter colour but as another one, fire as pink, for packs mix the channels.
float above_white(vec3 shown) {
    return max(min(shown.r, min(shown.g, shown.b)) / TONE_WHITE, 1.0);
}

// Neighbouring numbers lie far apart, so that a gradient across the region does not read as part of the curve.
int patch_cell(int index) {
    return (index * 611) % PATCH_COUNT;
}

int patch_index(int cell) {
    return (cell * 298) % PATCH_COUNT;
}

// So many of the patches that find out what black shows as are bright instead, the first ones: they tell whether the
// pack shows the patches where they were drawn, or bends the picture, as many do under water.
const int PATCH_MARKS = 37;

// The number of a black patch next to that mark.
int patch_beside(int mark) {
    int cell = patch_cell(mark);
    return patch_index(cell % PATCH_COLUMNS == 0 ? cell + 1 : cell - 1);
}

// Level 0 is black, level 1 is 2^range.x, the last one 2^range.y.
vec3 tone_value(vec3 level, vec2 range) {
    vec3 above = exp2(range.x + (level - 1.0) * (range.y - range.x) / float(TONE_LEVELS - 2));
    return mix(above, level * exp2(range.x), lessThan(level, vec3(1.0)));
}

vec3 tone_level(vec3 value, vec2 range) {
    vec3 above = 1.0 + (log2(max(value, 1e-9)) - range.x) * float(TONE_LEVELS - 2) / (range.y - range.x);
    vec3 below = value * exp2(-range.x);
    return clamp(mix(above, below, lessThan(above, vec3(1.0))), 0.0, float(TONE_LEVELS - 1));
}

// One cube slice per step of green next to each other, blue along x inside a slice, red along y.
vec3 tone_cube(sampler2D cube, int side, vec3 at) {
    float slice = min(floor(at.g), float(side - 2));
    vec2 size = vec2(side * side, side);
    vec2 uv = (vec2(slice * float(side) + at.b, at.r) + 0.5) / size;
    return mix(texture(cube, uv).rgb, texture(cube, uv + vec2(1.0 / float(side), 0.0)).rgb, at.g - slice);
}

vec3 tone_shown(sampler2D table, vec3 level) {
    return tone_cube(table, TONE_LEVELS, level);
}

// The level that shows as `goal`, which must not be above TONE_WHITE.
vec3 tone_wanted(sampler2D inverse, vec3 goal) {
    return tone_cube(inverse, TONE_GOALS, goal / TONE_WHITE * float(TONE_GOALS - 1));
}
