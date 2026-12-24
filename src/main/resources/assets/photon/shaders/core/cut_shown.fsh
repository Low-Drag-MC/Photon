#version 150

#moj_import <photon:pack_scene.glsl>

// A pack's scene as it will show on the screen, for what reads the scene to read.
uniform sampler2D Scene;

out vec4 fragColor;

void main() {
    vec3 same, over;
    fragColor = vec4(shown_as(toned(texelFetch(Scene, ivec2(gl_FragCoord.xy), 0).rgb), same, over), 1.0);
}
