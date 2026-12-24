#version 150

// A small overview of a buffer, each pixel the mean over its share of it.
uniform sampler2D Source;
// where the overview lies in the target, and its size
uniform vec2 Corner;
uniform vec2 Size;

out vec4 fragColor;

const int TAPS = 4;

void main() {
    ivec2 source = textureSize(Source, 0);
    vec3 sum = vec3(0.0);
    for (int y = 0; y < TAPS; y++) {
        for (int x = 0; x < TAPS; x++) {
            vec2 at = (floor(gl_FragCoord.xy - Corner) + (vec2(x, y) + 0.5) / float(TAPS)) / Size;
            vec3 color = texelFetch(Source, ivec2(at * vec2(source)), 0).rgb;
            sum += mix(clamp(color, 0.0, 65000.0), vec3(0.0), isnan(color));
        }
    }
    fragColor = vec4(sum / float(TAPS * TAPS), 1.0);
}
