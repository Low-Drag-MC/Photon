#version 150

#moj_import <photon:pack_tone.glsl>
#moj_import <photon:pack_distance.glsl>

// A small overview of a buffer, each pixel the mean over its share of it, of so many samples each way; in alpha the
// stops that the tone curve pass takes off there.
uniform sampler2D Source;
uniform int Taps;
// whether it is a layer, of which no more is taken than pack_scene.glsl lays over a scene, with its coverage in alpha
// instead
uniform int IsLayer;
// whether the layer's alpha is how much is seen through it, instead of how much it covers
uniform int SeenThrough;
// where the overview lies in the target, and its size
uniform vec2 Corner;
uniform vec2 Size;

out vec4 fragColor;

void main() {
    ivec2 source = textureSize(Source, 0);
    vec4 sum = vec4(0.0);
    for (int y = 0; y < Taps; y++) {
        for (int x = 0; x < Taps; x++) {
            vec2 at = (floor(gl_FragCoord.xy - Corner) + (vec2(x, y) + 0.5) / float(Taps)) / Size;
            vec4 color = texelFetch(Source, ivec2(at * vec2(source)), 0);
            color = mix(clamp(color, 0.0, 65000.0), vec4(0.0), isnan(color));
            float alpha = min(color.a, 1.0);
            sum += IsLayer == 1 ? vec4(min(color.rgb, above_white(color.rgb)), SeenThrough == 1 ? 1.0 - alpha : alpha)
                    : vec4(color.rgb, faded_stops(at));
        }
    }
    fragColor = sum / float(Taps * Taps);
}
