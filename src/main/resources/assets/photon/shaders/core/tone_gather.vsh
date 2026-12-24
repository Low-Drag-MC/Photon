#version 150

#moj_import <photon:pack_tone.glsl>

in vec3 Position;

uniform sampler2D Blacks;
uniform int WithoutHaze;

// 0 when the patches are not shown where they were drawn, and what is there is something else
flat out int InPlace;

// as much brighter than black the brightest has to be, for there to be anything to measure
const float SHOWS = 0.25;

float brightness(int index) {
    vec3 shown = texelFetch(Blacks, ivec2(index % PATCH_COLUMNS, index / PATCH_COLUMNS), 0).rgb;
    return min(max(shown.r, max(shown.g, shown.b)), 1.0);
}

void main() {
    gl_Position = vec4(Position.xy, 0.0, 1.0);
    int found = 0;
    if (WithoutHaze == 1) {
        for (int mark = 0; mark < PATCH_MARKS; mark++) {
            if (brightness(mark) - brightness(patch_beside(mark)) > SHOWS) found++;
        }
    }
    // a few may lie under something bright
    InPlace = WithoutHaze == 0 || found * 4 > PATCH_MARKS * 3 ? 1 : 0;
}
