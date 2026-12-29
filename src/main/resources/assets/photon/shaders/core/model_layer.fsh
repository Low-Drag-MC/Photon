#version 150

// One of the textures of a model, as many texels large as the lowest, into the part of one for all that shows it.

uniform sampler2D Layer;
uniform vec2 Corner;
uniform vec2 Texels;
uniform vec4 Tint;

out vec4 fragColor;

void main() {
    vec2 size = vec2(textureSize(Layer, 0));
    vec4 color = texelFetch(Layer, ivec2(min(fract((gl_FragCoord.xy + Corner) / Texels) * size, size - 1.0)), 0) * Tint;
    if (color.a < 0.004) discard;
    fragColor = color;
}
