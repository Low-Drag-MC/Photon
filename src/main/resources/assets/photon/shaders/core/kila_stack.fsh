#version 150

// The finished frame, bent.

#moj_import <photon:kila_stack.glsl>

out vec4 fragColor;

void main() {
    float light;
    vec3 bent = bent_picture(light);
    fragColor = vec4(bent * light, 1.0);
}
