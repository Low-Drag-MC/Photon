#version 330
#extension GL_ARB_separate_shader_objects : require

// Bends the finished frame by what KilaMaterial's stacked screen distortions added up (StackedDistortion).

#include <photon:engine.glsl>

uniform sampler2D DiffuseSampler;
// rg = the summed push in screen uv, b = how far their tints darken (negative brightens),
// a = 1 / (1 + the nearest distortion's eye depth), 0 where none drew — ⚠️ MIRRORED FROM kila.fsh (KILA_SCREEN_STACK)
uniform sampler2D OffsetSampler;
uniform sampler2D DepthSampler;
#ifdef KILA_STACK_FRINGE
// rg = the summed push times each distortion's colour fringe: red goes that much further, blue that much less far
// (the stacked distortions' second, fringe-only draw — StackedDistortion)
uniform sampler2D FringeSampler;
#endif

layout(location = 0) out vec4 fragColor;

void main() {
    // texelFetch: offsets and frame match texel for texel
    vec4 offset = texelFetch(OffsetSampler, ivec2(gl_FragCoord.xy), 0);
    vec2 size = vec2(textureSize(DiffuseSampler, 0));
    vec2 here = gl_FragCoord.xy / size;
    vec2 push = offset.rg;
    float kept = 1.0;
    if (offset.a > 0.0) {
        // what stands in front of the nearest distortion is not pulled into it
        float nearest = 1.0 / offset.a - 1.0;
        float there = photon_eye_depth(texture(DepthSampler, here + push).r);
        kept = clamp((there - nearest) / 0.25, 0.0, 1.0);
        push *= kept;
    }
#ifdef KILA_STACK_FRINGE
    vec2 fringe = texelFetch(FringeSampler, ivec2(gl_FragCoord.xy), 0).rg * kept;
    vec3 bent = vec3(texture(DiffuseSampler, here + push + fringe).r, texture(DiffuseSampler, here + push).g,
            texture(DiffuseSampler, here + push - fringe).b);
#else
    vec3 bent = texture(DiffuseSampler, here + push).rgb;
#endif
    fragColor = vec4(bent * max(1.0 - offset.b, 0.0), 1.0);
}
