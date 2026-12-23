#version 330
#extension GL_ARB_separate_shader_objects : require

// Dev test shader (not shipped): the low half of the camera position, as a colour (far_pictures).

#include <photon:engine.glsl>

layout(location = 0) out vec4 fragColor;

void main() {
    fragColor = vec4(clamp(U_CameraPositionLow.xyz * 0.5 + 0.5, 0.0, 1.0), 1.0);
}
