#version 330
#extension GL_ARB_separate_shader_objects : require

// Depth-of-field composite: blend toward the blurred image by how far a pixel is off the focus.
// The focus is FocusDistance blocks out, or the depth under Center (autofocus) while it is below 0.
// Off the focus is linear-depth distance / FocusRange (blocks); with Lens on it is that distance as
// a share of the pixel's own depth / FocusRange — fast up close, levelling off far away, as a lens
// blurs. Near/Far mirror the projection planes.

uniform sampler2D DiffuseSampler;
uniform sampler2D BlurSampler;
uniform sampler2D DepthSampler;

// member order = the JSON "uniforms" order (the PhotonPass contract)
layout(std140) uniform PhotonPass {
    vec2 Center;
    float FocusDistance;
    float FocusRange;
    float Lens;
    float Near;
    float Far;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

// reverse-Z: depth 1 is the near plane
float linearize(float depth) {
    return (Near * Far) / (Near + depth * (Far - Near));
}

void main() {
    float z = linearize(texture(DepthSampler, texCoord).r);
    float focus = FocusDistance >= 0.0 ? FocusDistance : linearize(texture(DepthSampler, Center).r);
    float off = abs(z - focus);
    if (Lens > 0.5) {
        off /= max(z, 0.01);
    }
    float coc = clamp(off / max(FocusRange, 0.0001), 0.0, 1.0);
    fragColor = mix(texture(DiffuseSampler, texCoord), texture(BlurSampler, texCoord), coc);
}
