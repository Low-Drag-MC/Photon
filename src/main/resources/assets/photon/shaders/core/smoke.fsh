#version 150

// Looks along the ray of a pixel through the box of a SmokeGrid. Places in it count in cells.

#moj_import <fog.glsl>
#moj_import <photon:vfx/smoke_fire.glsl>

uniform mat4 SmokeToCamera;
uniform mat4 ViewToSmoke;
uniform mat4 U_InverseProjectionMatrix;
uniform sampler2D SamplerSceneDepth;
uniform int SmokeSeesScene;

// colour times density, density
uniform sampler3D SmokeVolume;
// heat comes last
uniform sampler3D SmokeFlow;
uniform sampler3D SmokeLight;
// the most of either in every four cells
uniform sampler3D SmokeBricks;
// light of the fire
uniform sampler3D SmokeGlow;
// what gets there of the dynamic lights, and of the light of blocks and the sky as Minecraft counts it; if there is either
uniform sampler3D SmokeLamps;
uniform sampler3D SmokeAround;
uniform ivec2 SmokeLit;
uniform sampler2D Sampler2;
uniform vec3 SmokeSize;
// thickness, shadow, cells a step, the heat at which it glows most
uniform vec4 SmokeLook;
uniform vec3 SmokeHot;
uniform vec3 SmokeCool;
uniform vec3 SmokeFire;
uniform vec3 SmokeFadeLow;
uniform vec3 SmokeFadeHigh;

uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;
uniform int FogShape;

in vec4 clipPosition;
flat in vec3 blockLight;
flat in vec3 skyLight;

out vec4 fragColor;

const float NOTHING = 0.004;
const int MOST_STEPS = 1200;

vec3 unprojected(vec2 at, float depth) {
    vec4 view = U_InverseProjectionMatrix * vec4(at, depth, 1.0);
    return (ViewToSmoke * vec4(view.xyz / view.w, 1.0)).xyz;
}

float faded(vec3 at) {
    vec3 low = smoothstep(vec3(0.0), max(SmokeFadeLow, vec3(1e-3)), at);
    vec3 high = smoothstep(vec3(0.0), max(SmokeFadeHigh, vec3(1e-3)), SmokeSize - at);
    return low.x * low.y * low.z * high.x * high.y * high.z;
}

void main() {
    vec2 at = clipPosition.xy / clipPosition.w;
    float depth = SmokeSeesScene == 0 ? 1.0
            : texture(SamplerSceneDepth, gl_FragCoord.xy / vec2(textureSize(SamplerSceneDepth, 0))).r;
    vec3 eye = unprojected(at, -1.0);
    vec3 way = unprojected(at, depth * 2.0 - 1.0) - eye;
    float reach = length(way);
    way /= max(reach, 1e-6);
    vec3 slow = mix(way, vec3(1e-6), lessThan(abs(way), vec3(1e-6)));
    vec3 a = -eye / slow;
    vec3 b = (SmokeSize - eye) / slow;
    vec3 near = min(a, b);
    vec3 far = max(a, b);
    float begin = max(max(near.x, near.y), max(near.z, 0.0));
    float end = min(min(far.x, far.y), min(far.z, reach));
    if (begin >= end) discard;

    float blocks = length(mat3(SmokeToCamera) * way);
    float stride = SmokeLook.z;
    bool glows = dot(SmokeHot + SmokeCool, vec3(1.0)) > 0.0;
    // the same for a pixel from frame to frame
    float jitter = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
    float t = begin + stride * jitter;
    vec3 color = vec3(0.0);
    float seen = 1.0;
    float middle = 0.0;
    float glow = 0.0;
    for (int i = 0; i < MOST_STEPS && t < end && seen > 0.005; i++) {
        vec3 p = eye + way * t;
        ivec3 brick = clamp(ivec3(p) / 4, ivec3(0), ivec3(SmokeSize) / 4 - 1);
        if (texelFetch(SmokeBricks, brick, 0).r <= NOTHING) {
            vec3 sides = ((vec3(brick) + step(0.0, slow)) * 4.0 - p) / slow;
            t += max(ceil(min(sides.x, min(sides.y, sides.z)) / stride), 1.0) * stride;
            continue;
        }
        vec3 uvw = p / SmokeSize;
        float weight = faded(p);
        float distance = stride * blocks;
        vec4 smoke = texture(SmokeVolume, uvw);
        if (glows) {
            float hot = ps_fire(texture(SmokeFlow, uvw).w, SmokeLook.w);
            vec3 flame = mix(SmokeCool, SmokeHot, hot * hot) * (hot * weight * distance * seen);
            color += flame;
            glow += hot * weight * distance * seen;
        }
        if (smoke.a > NOTHING) {
            float covered = 1.0 - exp(-smoke.a * weight * SmokeLook.x * distance);
            vec2 through = texture(SmokeLight, uvw).rg;
            float shade = mix(1.0, 0.65 * through.r + 0.35 * (0.3 + 0.7 * through.g), SmokeLook.y);
            float inside = mix(1.0, 0.5 + 0.5 * through.g, SmokeLook.y);
            vec3 albedo = smoke.rgb / smoke.a;
            vec3 light;
            if (SmokeLit.y != 0) {
                vec2 levels = (texture(SmokeAround, uvw).rg * 15.0 + 0.5) / 16.0;
                vec3 ofBlocks = texture(Sampler2, vec2(levels.x, 0.5 / 16.0)).rgb;
                light = ofBlocks * inside + max(texture(Sampler2, levels).rgb - ofBlocks, vec3(0.0)) * shade;
            } else {
                light = blockLight * inside + skyLight * shade;
            }
            if (SmokeLit.x != 0) light += texture(SmokeLamps, uvw).rgb;
            if (glows) light += SmokeFire * texture(SmokeGlow, uvw).r;
            color += albedo * light * (covered * seen);
            middle += t * covered * seen;
            seen *= 1.0 - covered;
        }
        t += stride;
    }
    float covered = 1.0 - seen;
    if (covered <= 0.0 && glow <= 0.0) discard;
    vec4 around = SmokeToCamera * vec4(eye + way * (covered > 0.001 ? middle / covered : 0.5 * (begin + end)), 1.0);

    // what a vanilla particle does, for a colour that is already times its opacity
    float away = fog_distance(around.xyz, FogShape);
    float fog = (away < FogEnd ? smoothstep(FogStart, FogEnd, away) : 1.0) * FogColor.a;
    fragColor = vec4(mix(color, FogColor.rgb * covered, away <= FogStart ? 0.0 : fog), covered);
}
