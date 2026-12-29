#version 150

// Color that comes in from the edges of the screen like smoke. Reach = how far in, Ragged = how torn its rim is.

uniform sampler2D DiffuseSampler;
uniform vec2 ScreenSize;
uniform float GameTime;
uniform vec3 GlowColor;
uniform float Strength;
uniform float Reach;
uniform float Ragged;
uniform float Speed;

in vec2 texCoord;
out vec4 fragColor;

float hash(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y);
}

float smoke(vec2 p) {
    float sum = 0.0;
    float weight = 0.5;
    for (int i = 0; i < 4; i++) {
        sum += noise(p) * weight;
        p = p * 2.03 + 17.1;
        weight *= 0.5;
    }
    return sum;
}

void main() {
    vec4 texel = texture(DiffuseSampler, texCoord);
    vec2 middle = (texCoord - 0.5) * 2.0;
    float time = GameTime * 1200.0 * Speed;
    vec2 p = middle * vec2(ScreenSize.x / max(ScreenSize.y, 1.0), 1.0) * 1.6;
    vec2 bend = vec2(smoke(p + time * 0.31), smoke(p + 5.2 - time * 0.27)) - 0.5;
    float torn = smoke(p + bend * 1.8 + vec2(0.0, time * 0.4)) - 0.5;
    float out_ = pow(pow(abs(middle.x), 3.0) + pow(abs(middle.y), 3.0), 1.0 / 3.0) + torn * Ragged * 2.0;
    float glow = clamp(smoothstep(1.0 - Reach, 1.25, out_), 0.0, 1.0) * Strength;
    fragColor = vec4(texel.rgb * (1.0 - 0.6 * min(glow, 1.0)) + GlowColor * glow, texel.a);
}
