#version 150

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat4 SmokeToCamera;
uniform vec3 SmokeSize;
// block and sky light as Minecraft packs them; below zero for full brightness
uniform ivec2 SmokeLightAt;
uniform sampler2D Sampler2;

out vec4 clipPosition;
flat out vec3 blockLight;
flat out vec3 skyLight;

const int CORNERS[36] = int[](0, 4, 6, 0, 6, 2, 1, 3, 7, 1, 7, 5, 0, 1, 5, 0, 5, 4, 2, 6, 7, 2, 7, 3, 0, 2, 3, 0, 3, 1, 4, 5, 7, 4, 7, 6);

void main() {
    int corner = CORNERS[gl_VertexID];
    vec3 at = vec3(corner & 1, corner >> 1 & 1, corner >> 2) * SmokeSize;
    clipPosition = ProjMat * ModelViewMat * SmokeToCamera * vec4(at, 1.0);
    gl_Position = clipPosition;
    if (SmokeLightAt.x < 0) {
        blockLight = vec3(0.0);
        skyLight = vec3(1.0);
    } else {
        ivec2 texel = clamp(SmokeLightAt / 16, ivec2(0), ivec2(15));
        blockLight = texelFetch(Sampler2, ivec2(texel.x, 0), 0).rgb;
        skyLight = max(texelFetch(Sampler2, texel, 0).rgb - blockLight, vec3(0.0));
    }
}
