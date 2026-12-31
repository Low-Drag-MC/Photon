#version 150

// What of a picture glows, by its brightest channel: by luminance a pure blue would have to be fourteen times as bright.

uniform sampler2D inputSampler;
uniform float Threshold;

in vec2 texCoord;
out vec4 fragColor;

const float SOFTNESS = 0.1;
const float BRIGHTEST = 12.0;
const float TAMED = 0.12;

void main() {
    vec3 light = max(texture(inputSampler, texCoord).rgb, 0.0);
    float brightness = max(light.r, max(light.g, light.b));
    // one pixel that is no number would become a black square as large as the glow reaches
    if (!(brightness > 0.0 && brightness < 1e7)) {
        fragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }
    float above = max(brightness - Threshold, 0.0);
    // a single spark, however bright, is not to light up all around it
    float kept = min(above * above / (above + SOFTNESS), BRIGHTEST);
    fragColor = vec4(light * (kept / (1.0 + TAMED * kept) / brightness), 1.0);
}
