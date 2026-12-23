#version 330

// Dev test shader (not shipped): the low half of the camera position, as a colour (far_pictures).

#moj_import <photon:engine.glsl>

out vec4 fragColor;

void main() {
    fragColor = vec4(clamp(U_CameraPositionLow.xyz * 0.5 + 0.5, 0.0, 1.0), 1.0);
}
