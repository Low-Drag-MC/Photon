#version 330 core
#extension GL_ARB_conservative_depth : enable

// How far the nearest drop is, and the grain of the particle that is seen there.

#moj_import <photon:liquid_drop.glsl>

#ifdef GL_ARB_conservative_depth
layout(depth_greater) out float gl_FragDepth;
#endif

uniform sampler2D SamplerSceneDepth;
// how large a grain is, and whether there are any
uniform vec2 LiquidGrain;
uniform mat4 ModelViewMat;

layout(location = 0) out float front;
layout(location = 1) out vec4 grain;

vec4 hash(ivec3 at) {
    uint h = liquid_mix(at);
    return vec4(uvec4(h, h >> 8, h >> 16, h >> 24) & 0xFFu) / 255.0;
}

void main() {
    vec3 from = liquid_from();
    vec3 way = liquid_way();
    vec2 through;
    float off;
    if (!liquid_cross(from, way, through, off)) discard;
    vec3 at = from + way * through.x;
    float away = liquid_away(at);
    float depth = liquid_depth(away);
    if (depth > texture(SamplerSceneDepth, liquid_inWindow(gl_FragCoord.xy / LiquidScale, SamplerSceneDepth)).r) discard;
    front = away;
    gl_FragDepth = depth;
    if (LiquidGrain.y > 0.5) {
        // it stays on the particle, and does not flicker where a pixel is larger than one
        vec3 on = (at - drop.xyz) * mat3(ModelViewMat);
        float size = max(LiquidGrain.x, 1.2 / (liquid_pixels(away) * LiquidScale));
        grain = hash(ivec3(floor(on / size)) + int(dropRest.y * 4096.0));
        // alone it is only a few of them
        if (grain.w > dropLight.z + 0.35) discard;
    }
}
