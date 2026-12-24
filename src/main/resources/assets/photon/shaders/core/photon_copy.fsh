#version 330
#extension GL_ARB_separate_shader_objects : require

// Texel-for-texel copy between same-sized targets of different formats (PhotonFullscreenPass.copy);
// COPY_DEPTH: of a depth texture into a depth attachment (PhotonDepthCopy).

uniform sampler2D InSampler;

layout(location = 0) in vec2 texCoord;

#ifndef COPY_DEPTH
layout(location = 0) out vec4 fragColor;
#endif

void main() {
    vec4 texel = texelFetch(InSampler, ivec2(gl_FragCoord.xy), 0);
#ifdef COPY_DEPTH
    gl_FragDepth = texel.r;
#else
    fragColor = texel;
#endif
}
