#version 330 core

#moj_import <fog.glsl>
#moj_import <photon:particle.glsl>

uniform sampler2D Sampler2;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform int FogShape;

out float vertexDistance;
out vec2 texCoord0;
out vec4 vertexColor;
out vec3 photonViewPos;
out vec3 photonBaseColor;
// the same place in the next picture of a sheet, and how far it is on the way there
out vec3 photonNextFrame;

void main() {
    ParticleData data = getParticleData();

    vec4 viewPos = ModelViewMat * vec4(data.Position, 1.0);
    gl_Position = ProjMat * viewPos;
    photonViewPos = viewPos.xyz;
    photonBaseColor = data.Color.rgb;

    vertexDistance = fog_distance(data.Position, FogShape);
    texCoord0 = data.UV;
    vec4 frame = photon_data_uv_frame();
    vec4 next = photon_data_uv_frame_next();
    photonNextFrame = vec3(mix(next.xy, next.zw, (data.UV - frame.xy) / max(frame.zw - frame.xy, 1e-6)), photon_data_uv_blend());
    vertexColor = data.Color * texelFetch(Sampler2, data.LightUV / 16, 0);
}
