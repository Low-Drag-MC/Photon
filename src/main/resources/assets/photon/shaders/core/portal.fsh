#version 330
#extension GL_ARB_separate_shader_objects : require

// The stencil portal's fullscreen steps (client.render.portal.PortalStencil); every one writes depth or stencil, never colour.
//  PORTAL_COPY: the depth the drain tests against (DiffuseSampler) into the portal's own depth-stencil
//  PORTAL_SINK: the depth to the far plane (0 under reverse-Z), under a stencil test that keeps it inside the
//               open portals
//  PORTAL_OPEN: a portal's stencil id where its masks' coverage (DiffuseSampler alpha) is above the cutoff
// Which stencil value lands where is the pipeline's StencilTest; the shader only decides where a fragment is.

#ifndef PORTAL_SINK
uniform sampler2D DiffuseSampler;
#endif
#ifdef PORTAL_OPEN
layout(std140) uniform PortalParams {
    // x = the cutoff; the rest is padding to a vec4
    vec4 PortalCutoff;
};
#endif

layout(location = 0) out vec4 fragColor;

void main() {
    ivec2 texel = ivec2(gl_FragCoord.xy);
#if defined(PORTAL_COPY)
    gl_FragDepth = texelFetch(DiffuseSampler, texel, 0).r;
#elif defined(PORTAL_SINK)
    gl_FragDepth = 0.0;
#else
    if (texelFetch(DiffuseSampler, texel, 0).a <= PortalCutoff.x) discard;
#endif
    fragColor = vec4(0.0);
}
