#version 330 core

#moj_import <fog.glsl>
#moj_import <photon:particle.glsl>

uniform sampler2D Sampler2;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform int FogShape;

out float vertexDistance;
out vec4 vertexColor;
out vec3 lightHere;
out vec3 place;
out vec3 normal;
// see WaterLookBlock; without it there is nothing but the bare surface
out vec4 here;
out vec4 moves;
flat out vec4 looks;

void main() {
    ParticleData data = getParticleData();
    gl_Position = ProjMat * ModelViewMat * vec4(data.Position, 1.0);
    vertexDistance = fog_distance(data.Position, FogShape);
    vertexColor = data.Color;
    lightHere = texelFetch(Sampler2, data.LightUV / 16, 0).rgb;
    place = data.Position;
    normal = data.Normal;
    here = photon_custom_data(0);
    moves = photon_custom_data(1);
    looks = photon_custom_data(2);
}
