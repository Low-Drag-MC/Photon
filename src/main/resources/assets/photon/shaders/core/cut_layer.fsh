#version 150

#moj_import <photon:pack_tone.glsl>

// Lays a finished layer over a pack's scene, before the pack's bloom and tone curve. The two are mixed the way they
// would be on the screen, and what is written is the scene colour the pack will show as that mixture.
uniform sampler2D Scene;
uniform sampler2D Layer;
uniform sampler2D ToneTable;
uniform sampler2D ToneInverse;
uniform vec2 ToneRange;
// times this, a scene colour is what the pack's tone curve gets
uniform float Factor;
uniform vec2 PictureSize;
// the layer's alpha: 0 how much it covers, 1 how much is seen through it
uniform int SeenThrough;

out vec4 fragColor;

const float LARGEST = 65000.0;
const float MOST_LOST = 0.2;

vec3 scene_colour(vec3 shown) {
    return tone_value(tone_wanted(ToneInverse, shown), ToneRange);
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec4 layer = textureSize(Layer, 0) == ivec2(PictureSize) ? texelFetch(Layer, pixel, 0)
            : texture(Layer, gl_FragCoord.xy / PictureSize);
    float kept = clamp(SeenThrough == 1 ? layer.a : 1.0 - layer.a, 0.0, 1.0);
    // untouched pixels keep their bits, whatever the table is worth
    if (kept == 1.0 && layer.rgb == vec3(0.0) || any(isnan(layer))) discard;

    vec3 scene = texelFetch(Scene, pixel, 0).rgb;
    scene = mix(clamp(scene * Factor, 0.0, LARGEST), vec3(0.0), isnan(scene));
    vec3 shown = min(tone_shown(ToneTable, tone_level(scene, ToneRange)), TONE_WHITE);
    vec3 same = scene_colour(shown);
    // white says nothing about how bright a thing is, but the pack's bloom and half of it seen through a layer do
    vec3 over = mix(vec3(1.0), max(scene / max(same, 1e-9), 1.0), greaterThanEqual(shown, vec3(TONE_WHITE)));
    vec3 goal = max(layer.rgb + shown * over * kept, 0.0);
    vec3 colour = scene_colour(min(goal, TONE_WHITE)) * max(goal / TONE_WHITE, 1.0);
    // What the table loses on the way there and back stays with the scene, so that a trace of a layer changes a
    // trace. More than that is not lost but hidden: packs cut off the darkest light, which would come out here.
    colour += kept * clamp(scene - same * over, -MOST_LOST * same, MOST_LOST * same);
    fragColor = vec4(clamp(colour / Factor, 0.0, LARGEST), 1.0);
}
