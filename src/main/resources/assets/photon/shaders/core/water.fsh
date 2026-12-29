#version 330 core

// The surface of clear water: what is behind it bends with the surface and takes on the particle's color, more of it
// the deeper the water is. Lights shine back from it. Water Look has it draw foam, ripples and the light on the ground.

#moj_import <fog.glsl>
#moj_import <photon:soft_particle.glsl>
#moj_import <photon:vfx/water.glsl>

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
// where it is in the pattern (xz), how much foam there is, how much light its shape gathers
in vec4 here;
// how far what floats has come (xz), the time, how large a cell is
in vec4 moves;
// how strong ripples and light are, how large bubbles, how far one sees into it: 0 where nobody says
flat in vec4 looks;

out vec4 fragColor;

float eyeAt(vec2 uv) {
    return photon_eye_from_ndcz(texture(SamplerSceneDepth, uv).r * 2.0 - 1.0);
}

void main() {
    vec3 towards = normalize(-place);
    vec3 n = normalize(normal);
    bool above = dot(n, towards) >= 0.0;
    if (!above) n = -n;

    bool detailed = looks.w > 0.0;
    vec2 at = here.xy - moves.xy * 0.5, step = fwidth(at);
    float fine = max(step.x, step.y);
    if (detailed && looks.x > 0.0) {
        vec2 rises = vec2(0.0);
        for (int i = 0; i < PV_RIPPLES; i++) {
            float share = (1.0 - pv_rippleShare(i, moves.w)) * pv_rippleShare(i, fine);
            if (share > 0.0) rises += pv_ripple(i, at, moves.z).yz * share;
        }
        n = normalize(n - vec3(rises.x, 0.0, rises.y) * (looks.x * sign(n.y)));
    }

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
    float murk = 1.0 - exp(-deep * Murkiness * (detailed ? 1.33 / looks.w : 1.0));
    if (detailed) {
        // on the ground that is seen, not on the surface over it
        vec3 way = place * (deep / max(eye, 1e-3));
        vec2 ground = at + way.xz, wide = fwidth(ground);
        float light = here.w + looks.y * pv_lightNet(ground, moves.z) * 0.42 * (1.0 - smoothstep(0.15, 0.5, max(wide.x, wide.y))) * exp(way.y * 0.55 - length(way) * 0.15);
        tint = mix(tint, vec3(1.0), 0.6 * clamp(light, 0.0, 1.0)) * (0.95 + light);
    }
    vec3 color = mix(behind * mix(vec3(1.0), tint, min(deep * 8.0, 1.0)), tint * lightHere * 0.6, murk);

    float facing = max(dot(n, towards), 0.0);
    float mirrored = 0.02 + 0.98 * pow(max(1.0 - facing, 0.0), 5.0);
    vec3 back = reflect(-towards, n);
    color = mix(color, Sky.rgb * lightHere * (0.6 + 0.4 * clamp(back.y, 0.0, 1.0)), mirrored * Sky.a);
    color += LightColor.rgb * lightHere * (LightColor.a * pow(max(dot(back, normalize(LightDirection)), 0.0), Shine));

    // thin where it meets the shore
    float covers = clamp(deep * 40.0, 0.0, 1.0);
    if (detailed && here.z > 0.02 && looks.z > 0.0) {
        float bubble = max(looks.z, 0.01);
        vec2 foam = mix(pv_lace((here.xy - moves.xy) / bubble, here.z), vec2(smoothstep(0.1, 1.0, here.z)), smoothstep(0.2, 0.6, fine / bubble));
        color = mix(color, lightHere * mix(vec3(0.78, 0.86, 0.88), vec3(1.0), foam.y), foam.x * 0.95);
        covers = max(covers, foam.x * 0.95);
    }
    float alpha = vertexColor.a * ColorModulator.a * covers;
    if (alpha < 0.003) discard;
    fragColor = linear_fog(vec4(color, alpha), vertexDistance, FogStart, FogEnd, FogColor);
}
