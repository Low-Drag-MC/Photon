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

void main() {
    ParticleData data = getParticleData();
    gl_Position = ProjMat * ModelViewMat * vec4(data.Position, 1.0);
    vertexDistance = fog_distance(data.Position, FogShape);
    vertexColor = data.Color;
    lightHere = texelFetch(Sampler2, data.LightUV / 16, 0).rgb;
    place = data.Position;
    normal = data.Normal;
}
