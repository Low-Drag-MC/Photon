#version 150

#moj_import <photon:pack_tone.glsl>

// What became of a layer, each pixel over its share of the screen. In red how many times the light the pack was handed
// a patch would have to be to show as what is seen there, the mean of what tells times green; in green how much of the
// share tells, in blue how much of it the layer is in; in alpha how much of the light the pack was handed is its.
uniform sampler2D Layer;
// what the pack was handed, a pixel for every tap, and what is on the screen
uniform sampler2D Handed;
uniform sampler2D Screen;
uniform sampler2D ToneTable;
uniform sampler2D ToneInverse;
uniform vec2 ToneRange;
// So many times less light than a patch that shows as it is meant to is what the layer was given.
uniform float Less;
// of the lower edge in the target
uniform float Corner;

out vec4 fragColor;

// as in Outcome
const int TAPS = 4;
// With less there is little of the layer, and with more in its strongest channel more light would not show.
const float DARK = 0.15;
const float BRIGHT = 0.9;
// Light laid over it makes nothing darker. Something else was drawn there later, or it has only just come there, and
// the pack still mixes it with the frames before.
const float COVERED = 0.9;
const float MOST = 10000.0;

float brightness(vec3 colour) {
    return dot(colour, vec3(1.0 / 3.0));
}

vec3 scene_colour(vec3 shown) {
    return tone_value(tone_wanted(ToneInverse, min(shown, TONE_WHITE)), ToneRange);
}

void main() {
    ivec2 cell = ivec2(gl_FragCoord.xy - vec2(0.0, Corner));
    vec4 sum = vec4(0.0);
    for (int y = 0; y < TAPS; y++) {
        for (int x = 0; x < TAPS; x++) {
            ivec2 tap = cell * TAPS + ivec2(x, y);
            vec2 at = (vec2(tap) + 0.5) / vec2(textureSize(Handed, 0));
            float layer = brightness(texelFetch(Layer, ivec2(at * vec2(textureSize(Layer, 0))), 0).rgb);
            if (!(layer > 0.0)) continue;
            vec3 handed = texelFetch(Handed, tap, 0).rgb;
            vec3 meant = tone_shown(ToneTable, tone_level(handed, ToneRange));
            sum.a += dot(handed, vec3(0.2126, 0.7152, 0.0722)) * min(layer / max(brightness(meant), 1e-3), 1.0);
            if (layer < DARK) continue;
            sum.b += 1.0;
            float strongest = max(meant.r, max(meant.g, meant.b));
            if (strongest < DARK || strongest > BRIGHT) continue;
            // By the light and not by how bright it shows, and by as much of it as is of the same colour: a grey haze
            // over something red is no more red.
            vec3 given = scene_colour(meant);
            vec3 seen = scene_colour(texelFetch(Screen, ivec2(at * vec2(textureSize(Screen, 0))), 0).rgb);
            float times = Less * dot(seen, given) / dot(given, given);
            if (!(times > COVERED)) continue;
            sum.rg += vec2(min(times, MOST), 1.0);
        }
    }
    fragColor = sum / float(TAPS * TAPS);
}
