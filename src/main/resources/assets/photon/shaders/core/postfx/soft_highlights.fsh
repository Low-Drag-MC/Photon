#version 150

// Brings what is brighter than white back into range by its brightest channel, so that it keeps its hue and its shape.
// Knee: what is darker stays as it is. Whitening: how fast the brightest lights turn white, 0 = never.

uniform sampler2D DiffuseSampler;
uniform float Knee;
uniform float Whitening;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec4 texel = texture(DiffuseSampler, texCoord);
    float brightest = max(texel.r, max(texel.g, texel.b));
    float knee = clamp(Knee, 0.0, 0.99);
    if (brightest > knee) {
        float room = 1.0 - knee;
        float kept = knee + room * (1.0 - exp((knee - brightest) / room));
        float white = 1.0 - exp((kept - brightest) * max(Whitening, 0.0));
        texel.rgb = mix(texel.rgb * (kept / brightest), vec3(kept), white);
    }
    fragColor = texel;
}
