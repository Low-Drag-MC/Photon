#version 150

#moj_import <photon:pack_tone.glsl>

// A small overview of a buffer, each pixel the mean over its share of it, of so many samples each way.
uniform sampler2D Source;
uniform int Taps;
// whether it is a layer, of which no more is taken than pack_scene.glsl lays over a scene
uniform int IsLayer;
// where the overview lies in the target, and its size
uniform vec2 Corner;
uniform vec2 Size;

out vec4 fragColor;

void main() {
    ivec2 source = textureSize(Source, 0);
    vec3 sum = vec3(0.0);
    for (int y = 0; y < Taps; y++) {
        for (int x = 0; x < Taps; x++) {
            vec2 at = (floor(gl_FragCoord.xy - Corner) + (vec2(x, y) + 0.5) / float(Taps)) / Size;
            vec3 color = texelFetch(Source, ivec2(at * vec2(source)), 0).rgb;
            color = mix(clamp(color, 0.0, 65000.0), vec3(0.0), isnan(color));
            sum += IsLayer == 1 ? min(color, above_white(color)) : color;
        }
    }
    fragColor = vec4(sum / float(Taps * Taps), 1.0);
}
