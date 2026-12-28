#version 430

// Copies a part of a texture to where the kernels that pick points of a surface find its colours.
layout(local_size_x = 8, local_size_y = 8) in;

layout(std430, binding = 0) buffer Surface { uint surface[]; };
layout(binding = SOURCE_SLOT) uniform sampler2D source;

layout(std140, binding = 0) uniform Settings {
    // the part, in texels
    int fromX, fromY, wide, high;
    // how many are taken of it each way
    int width, height;
    // how many there are across the lowest of its layers, which this one may have more or less of
    int acrossX, acrossY;
    int to;
    // 0 for the lowest
    int covers;
    vec4 tint;
};

void main() {
    ivec2 at = ivec2(gl_GlobalInvocationID.xy);
    if (at.x >= width || at.y >= height) return;
    vec2 texel = vec2(fromX, fromY) + floor((vec2(at) + 0.5) * vec2(wide, high) / vec2(width, height));
    ivec2 whole = textureSize(source, 0);
    vec4 color = texelFetch(source, ivec2(fract((texel + 0.5) / vec2(acrossX, acrossY)) * vec2(whole)), 0) * tint;
    int place = to + at.y * width + at.x;
    if (covers != 0) {
        vec4 below = unpackUnorm4x8(surface[place]);
        float alpha = color.a + below.a * (1.0 - color.a);
        color = vec4(alpha > 0.0 ? mix(below.rgb * below.a, color.rgb, color.a) / alpha : vec3(0.0), alpha);
    }
    surface[place] = packUnorm4x8(color);
}
