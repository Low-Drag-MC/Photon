#version 150

#moj_import <photon:pack_scene.glsl>
#moj_import <photon:kila_stack.glsl>

// A pack's scene, bent. Moving a colour needs no table, only darkening it for the screen does.
out vec4 fragColor;

void main() {
    if (!is_bent()) discard;
    float light;
    vec3 bent = bent_picture(light);
    fragColor = vec4(light == 1.0 ? bent : laid_over(bent, vec3(0.0), light), 1.0);
}
