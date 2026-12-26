#version 150

#moj_import <photon:pack_tone.glsl>

uniform sampler2D Values;
// lower left pixel of the region
uniform vec2 Corner;
// 0 greys, 1 table levels, 2 the colours in Values by number, 3 the picture in Values, 4 black with marks
uniform int Mode;
// Mode 1 and 2: number of the first patch
uniform int First;
// Mode 0: log2 of the first and the last grey; Mode 1 and 4: range of the table
uniform vec2 Range;
// Mode 0: how many greys there are before they start over, and how many of the first ones are black
uniform int Greys;
uniform int Blacks;
// Mode 3: pixel of the picture at the corner, its size in Values, and a factor on its colours
uniform vec4 Picture;

out vec4 fragColor;

void main() {
    vec2 pixel = gl_FragCoord.xy - Corner;
    if (Mode == 3) {
        fragColor = vec4(texelFetch(Values, ivec2((Picture.xy + pixel) * Picture.z), 0).rgb * Picture.w, 1.0);
        return;
    }
    ivec2 cell = ivec2(pixel) / PATCH_SIZE;
    int index = patch_index(cell.y * PATCH_COLUMNS + cell.x);
    vec3 color;
    if (Mode == 0) {
        int grey = index % Greys;
        color = grey < Blacks ? vec3(0.0) : vec3(exp2(mix(Range.x, Range.y, float(grey) / float(Greys - 1))));
    } else if (Mode == 4) {
        color = vec3(index < PATCH_MARKS ? exp2(Range.y) : 0.0);
    } else {
        int number = First + index;
        if (Mode == 1) {
            ivec3 level = ivec3(number / (TONE_LEVELS * TONE_LEVELS), number / TONE_LEVELS % TONE_LEVELS, number % TONE_LEVELS);
            color = tone_value(vec3(level), Range);
        } else {
            int width = textureSize(Values, 0).x;
            color = texelFetch(Values, ivec2(number % width, number / width), 0).rgb;
        }
    }
    fragColor = vec4(color, 1.0);
}
