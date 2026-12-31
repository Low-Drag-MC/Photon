#version 330 core
#extension GL_ARB_enhanced_layouts : require

// a light looks the same way everywhere
#define PHOTON_PARALLEL_VIEW
#moj_import <photon:particle.glsl>

// from where the camera was when the instances were written to where it is
uniform vec3 Shift;
// of the texture
uniform vec4 Region;

// MIRRORED IN ShadowCaster
layout(xfb_buffer = 0, xfb_stride = 28) out;
layout(xfb_offset = 0) out vec3 shapePosition;
layout(xfb_offset = 12) flat out uint shapeColor;
layout(xfb_offset = 16) out vec2 shapeUv;
layout(xfb_offset = 24) flat out uint shapeNormal;

uint inBytes(vec4 v) {
    uvec4 bytes = uvec4(ivec4(round(v))) & 255u;
    return bytes.x | bytes.y << 8 | bytes.z << 16 | bytes.w << 24;
}

void main() {
    ParticleData data = getParticleData();
    shapePosition = data.Position + Shift;
    shapeColor = inBytes(clamp(data.Color, 0.0, 1.0) * 255.0);
    shapeUv = mix(Region.xy, Region.zw, data.UV);
    shapeNormal = inBytes(vec4(clamp(data.Normal, -1.0, 1.0), 0.0) * 127.0);
    gl_Position = vec4(shapePosition, 1.0);
}
