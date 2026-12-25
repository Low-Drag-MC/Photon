// Changes a shader pack's scene, before its bloom and tone curve, by what it shows as on the screen.
// PackScene.Canvas.draw fills the uniforms in; the shader's json has to declare all four.

#moj_import <photon:pack_tone.glsl>

uniform sampler2D ToneTable;
uniform sampler2D ToneInverse;
uniform vec2 ToneRange;
// times this, a scene colour is what the pack's tone curve gets
uniform float Factor;

const float LARGEST = 65000.0;
const float MOST_LOST = 0.2;
// as far from what the scene shows, a layer is not the scene any more
const float ANOTHER_COLOUR = 0.1;
// Times the light it takes to show as BRIGHT, no more for any colour up to white. Packs show the last bit to white,
// and strong colours not at all, by ever more of it, which brings them hardly closer but makes them glow like lamps.
const float MOST_LIGHT = 3.0;
const float BRIGHT = 200.0 / 255.0;

vec3 scene_colour(vec3 shown) {
    return tone_value(tone_wanted(ToneInverse, shown), ToneRange);
}

vec3 toned(vec3 scene) {
    return mix(clamp(scene * Factor, 0.0, LARGEST), vec3(0.0), isnan(scene));
}

// What a toned() scene colour shows as on the screen, and `over` times that where it shows as white: white says
// nothing about how bright a thing is, but the pack's bloom and half of it seen through a layer do. `same` is the
// darkest toned() colour that shows as the same.
vec3 shown_as(vec3 scene, out vec3 same, out vec3 over) {
    vec3 shown = min(tone_shown(ToneTable, tone_level(scene, ToneRange)), TONE_WHITE);
    same = scene_colour(shown);
    over = mix(vec3(1.0), max(scene / max(same, 1e-9), 1.0), greaterThanEqual(shown, vec3(TONE_WHITE)));
    return shown * over;
}

// The scene colour the pack shows as `added` over what is left of `scene`. The two are mixed the way they would be
// on the screen.
vec3 laid_over(vec3 scene, vec3 added, float kept) {
    scene = toned(scene);
    vec3 same, over;
    vec3 shown = shown_as(scene, same, over);
    vec3 seen = shown * kept;
    vec3 goal = clamp(added + seen, 0.0, LARGEST);
    vec3 bright = scene_colour(vec3(BRIGHT));
    float most = MOST_LIGHT * max(bright.r, max(bright.g, bright.b));
    // a layer that puts out what it read of the scene changes nothing
    float alike = clamp(1.0 - distance(goal, shown) / ANOTHER_COLOUR, 0.0, 1.0);
    vec3 colour = min(scene_colour(min(goal, TONE_WHITE)), max(vec3(most), scene))
            * max(max(seen, goal * alike) / TONE_WHITE, above_white(goal));
    // What the table loses on the way there and back stays with the scene, so that a trace of a layer changes a
    // trace. More than that is not lost but hidden: packs cut off the darkest light, which would come out here.
    colour += max(kept, alike) * clamp(scene - same * over, -MOST_LOST * same, MOST_LOST * same);
    return clamp(colour / Factor, 0.0, LARGEST);
}
