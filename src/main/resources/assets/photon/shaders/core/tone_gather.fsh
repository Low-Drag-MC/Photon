#version 150

#moj_import <photon:pack_tone.glsl>

// Reads the patches of a region back into a texture, in the order of their numbers.
uniform sampler2D Shown;
// what black patches showed as in the same places
uniform sampler2D Blacks;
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

const vec3 DISPLAY = vec3(2.2);

void main() {
    int index = int(gl_FragCoord.y) * Width + int(gl_FragCoord.x) - First;
    if (InPlace == 0 || index < 0 || index >= PATCH_COUNT) discard;
    int cell = patch_cell(index);
    ivec2 at = ivec2(cell % PATCH_COLUMNS, cell / PATCH_COLUMNS) * PATCH_SIZE + PATCH_SIZE / 2;
    vec3 shown = texelFetch(Shown, ivec2(Corner) + at, 0).rgb;
    if (WithoutHaze == 1) {
        int black = index < PATCH_MARKS ? patch_beside(index) : index;
        vec3 haze = texelFetch(Blacks, ivec2(black % PATCH_COLUMNS, black / PATCH_COLUMNS), 0).rgb;
        shown = pow(max(pow(max(shown, 0.0), DISPLAY) - pow(max(haze, 0.0), DISPLAY), 0.0), 1.0 / DISPLAY);
    }
    // one bad number would stay in the table for good
    fragColor = vec4(mix(clamp(shown, 0.0, 65000.0), vec3(0.0), isnan(shown)), Weight);
}
