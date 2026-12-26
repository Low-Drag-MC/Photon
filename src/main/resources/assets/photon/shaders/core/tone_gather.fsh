#version 150

#moj_import <photon:pack_tone.glsl>

// Reads the patches of a region back into a texture, in the order of their numbers.
uniform sampler2D Shown;
// what black patches showed as in the same places
uniform sampler2D Blacks;
// see ToneScale
uniform sampler2D Scale;
uniform vec2 Corner;
// pixel of the target that patch 0 goes to, counted along its rows
uniform int First;
uniform int Width;
// share of the old value that is replaced
uniform float Weight;
// 1 to leave out the light the pack lays over everything, which is what black shows
uniform int WithoutHaze;

flat in int InPlace;

out vec4 fragColor;

const int SCALE_STEPS = 128;
const float SCALE_DARKEST = -16.0;
const float SCALE_BRIGHTEST = 15.5;
const float STOPS = (SCALE_BRIGHTEST - SCALE_DARKEST) / float(SCALE_STEPS - 2);
const float DISPLAY = 2.2;

float scale_at(int step, int channel) {
    return texelFetch(Scale, ivec2(step, 0), 0)[channel];
}

// The light that shows as that. Where it is the same for much of it, the least or the most of it.
float light_of(float shown, int channel, bool least) {
    int below = 0;
    int above = SCALE_STEPS - 1;
    while (above - below > 1) {
        int middle = (below + above) / 2;
        float there = scale_at(middle, channel);
        if (there < shown || !least && there == shown) below = middle;
        else above = middle;
    }
    float low = scale_at(below, channel);
    float high = scale_at(above, channel);
    float part = high > low ? clamp((shown - low) / (high - low), 0.0, 1.0) : least ? 0.0 : 1.0;
    return below == 0 ? part * exp2(SCALE_DARKEST) : exp2(SCALE_DARKEST + (float(below - 1) + part) * STOPS);
}

float shown_of(float light, int channel) {
    float share = light * exp2(-SCALE_DARKEST);
    float step = clamp(share < 1.0 ? share : 1.0 + log2(share) / STOPS, 0.0, float(SCALE_STEPS - 1));
    int below = min(int(step), SCALE_STEPS - 2);
    return mix(scale_at(below, channel), scale_at(below + 1, channel), step - float(below));
}

float without(float haze, float shown, int channel) {
    // white with less light over it is still white; the scale is kept in fewer bits than that
    if (shown >= scale_at(SCALE_STEPS - 1, channel) - 0.5 / 255.0) return shown;
    // Some packs show black as a dark grey, or add their glow after the curve. That is no light of the scene: where the
    // curve is steep, far too much would go with it.
    float onScreen = pow(max(pow(max(shown, 0.0), DISPLAY) - pow(max(haze, 0.0), DISPLAY), 0.0), 1.0 / DISPLAY);
    return max(onScreen, shown_of(max(light_of(shown, channel, false) - light_of(haze, channel, true), 0.0), channel));
}

void main() {
    int index = int(gl_FragCoord.y) * Width + int(gl_FragCoord.x) - First;
    if (InPlace == 0 || index < 0 || index >= PATCH_COUNT) discard;
    int cell = patch_cell(index);
    ivec2 at = ivec2(cell % PATCH_COLUMNS, cell / PATCH_COLUMNS) * PATCH_SIZE + PATCH_SIZE / 2;
    vec3 shown = texelFetch(Shown, ivec2(Corner) + at, 0).rgb;
    // one bad number would stay in the table for good
    shown = mix(clamp(shown, 0.0, 65000.0), vec3(0.0), isnan(shown));
    if (WithoutHaze == 1) {
        int black = index < PATCH_MARKS ? patch_beside(index) : index;
        vec3 haze = texelFetch(Blacks, ivec2(black % PATCH_COLUMNS, black / PATCH_COLUMNS), 0).rgb;
        for (int c = 0; c < 3; c++) shown[c] = without(haze[c], shown[c], c);
    }
    fragColor = vec4(shown, Weight);
}
