#version 330 core

// The surface of clear water: what is behind it bends with the surface and takes on the particle's color, more of it
// the deeper the water is. Lights shine back from it.

#moj_import <fog.glsl>
#moj_import <photon:soft_particle.glsl>

uniform sampler2D SamplerSceneColor;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;

uniform float Refraction;
uniform float Murkiness;
uniform vec4 Sky;
uniform vec3 LightDirection;
uniform vec4 LightColor;
uniform float Shine;

in float vertexDistance;
in vec4 vertexColor;
in vec3 lightHere;
in vec3 place;
in vec3 normal;

out vec4 fragColor;

float eyeAt(vec2 uv) {
    return photon_eye_from_ndcz(texture(SamplerSceneDepth, uv).r * 2.0 - 1.0);
}

void main() {
    vec3 towards = normalize(-place);
    vec3 n = normalize(normal);
    bool above = dot(n, towards) >= 0.0;
    if (!above) n = -n;

    vec2 uv = gl_FragCoord.xy / vec2(textureSize(SamplerSceneDepth, 0));
    float eye = photon_eye_from_ndcz(gl_FragCoord.z * 2.0 - 1.0);
    float deep = max(eyeAt(uv) - eye, 0.0);
    // only by how much it is off from level: still water would shift everything
    vec3 tilt = mat3(ModelViewMat) * (n - vec3(0.0, above ? 1.0 : -1.0, 0.0));
    vec2 bend = tilt.xy * vec2(ProjMat[0][0], ProjMat[1][1]) * (0.5 * Refraction * min(deep, 1.0) / max(eye, 0.3));
    float there = eyeAt(uv + bend) - eye;
    // what stands out of the water in front of it is not behind it
    if (there > 0.0) deep = there;
    else bend = vec2(0.0);

    vec3 behind = texture(SamplerSceneColor, uv + bend).rgb;
    vec3 tint = vertexColor.rgb * ColorModulator.rgb;
    float murk = 1.0 - exp(-deep * Murkiness);
    vec3 color = mix(behind * mix(vec3(1.0), tint, min(deep * 8.0, 1.0)), tint * lightHere * 0.6, murk);

    float facing = max(dot(n, towards), 0.0);
    float mirrored = 0.02 + 0.98 * pow(1.0 - facing, 5.0);
    vec3 back = reflect(-towards, n);
    color = mix(color, Sky.rgb * lightHere * (0.6 + 0.4 * clamp(back.y, 0.0, 1.0)), mirrored * Sky.a);
    color += LightColor.rgb * lightHere * (LightColor.a * pow(max(dot(back, normalize(LightDirection)), 0.0), Shine));

    // thin where it meets the shore
    float alpha = vertexColor.a * ColorModulator.a * clamp(deep * 40.0, 0.0, 1.0);
    if (alpha < 0.003) discard;
    fragColor = linear_fog(vec4(color, alpha), vertexDistance, FogStart, FogEnd, FogColor);
}
