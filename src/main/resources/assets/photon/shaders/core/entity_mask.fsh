#version 150

// An entity in the CustomMask: R = the id of its group / 255, see mask.fsh.

uniform sampler2D Sampler0;
uniform sampler2D Sampler1; // the depth of the scene, the entity in it
uniform mat4 ProjMat;
uniform float MaskValue;
uniform float ThroughWalls;

in vec2 texCoord0;

out vec4 fragColor;

void main() {
    if (texture(Sampler0, texCoord0).a < 0.1) discard;
    if (ThroughWalls < 0.5) {
        float away = 1.0 / gl_FragCoord.w;
        float front = texelFetch(Sampler1, ivec2(gl_FragCoord.xy), 0).r;
        // in blocks; its own surface is there too, not quite in the same place
        float behind = (gl_FragCoord.z - front) * 2.0 * away * away / max(abs(ProjMat[3][2]), 1e-6);
        if (behind > 0.08 + 0.01 * away) discard;
    }
    fragColor = vec4(MaskValue, 0.0, 0.0, 1.0);
}
