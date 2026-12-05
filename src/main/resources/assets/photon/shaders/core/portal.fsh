#version 150

// The stencil portal's fullscreen steps; every one writes depth or stencil, never colour.
//  0: copy the scene depth the build tests against (DiffuseSampler) into the portal's own depth
//  1: push the depth to the far plane, under a stencil test that keeps it inside the portals
//  2: open a portal where the mask coverage (DiffuseSampler alpha) is above Cutoff
uniform sampler2D DiffuseSampler;
uniform float PortalMode;
uniform float Cutoff;

out vec4 fragColor;

void main() {
    ivec2 texel = ivec2(gl_FragCoord.xy);
    if (PortalMode < 0.5) {
        gl_FragDepth = texelFetch(DiffuseSampler, texel, 0).r;
    } else if (PortalMode < 1.5) {
        gl_FragDepth = 1.0;
    } else {
        if (texelFetch(DiffuseSampler, texel, 0).a <= Cutoff) discard;
        gl_FragDepth = gl_FragCoord.z;
    }
    fragColor = vec4(0.0);
}
