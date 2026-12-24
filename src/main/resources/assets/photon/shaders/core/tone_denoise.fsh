#version 150

#moj_import <photon:pack_tone.glsl>

// The measured table with less noise: neighbouring numbers were measured far apart, where the pack may let fog
// through or not. Each entry becomes the middle of a parabola fitted to the five around it, along all three axes.
uniform sampler2D Measured;

out vec4 fragColor;

const int REACH = 2;

// Least squares for the entries -2 to 2 away; the last ones have fewer neighbours.
float[5] weights(int level) {
    int fromEdge = min(level, TONE_LEVELS - 1 - level);
    if (fromEdge == 0) return float[5](0.0, 0.0, 1.0, 0.0, 0.0);
    if (fromEdge > 1) return float[5](-3.0 / 35.0, 12.0 / 35.0, 17.0 / 35.0, 12.0 / 35.0, -3.0 / 35.0);
    return level == 1 ? float[5](0.0, 0.15, 0.55, 0.45, -0.15) : float[5](-0.15, 0.45, 0.55, 0.15, 0.0);
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    ivec3 here = ivec3(pixel.y, pixel.x / TONE_LEVELS, pixel.x % TONE_LEVELS);
    float[5] red = weights(here.r);
    float[5] green = weights(here.g);
    float[5] blue = weights(here.b);
    vec3 sum = vec3(0.0);
    for (int r = 0; r < 5; r++) {
        if (red[r] == 0.0) continue;
        for (int g = 0; g < 5; g++) {
            float weight = red[r] * green[g];
            if (weight == 0.0) continue;
            for (int b = 0; b < 5; b++) {
                if (blue[b] == 0.0) continue;
                ivec3 level = here + ivec3(r, g, b) - REACH;
                vec3 shown = texelFetch(Measured, ivec2(level.g * TONE_LEVELS + level.b, level.r), 0).rgb;
                sum += weight * blue[b] * clamp(shown, 0.0, 1.0);
            }
        }
    }
    fragColor = vec4(sum, 1.0);
}
