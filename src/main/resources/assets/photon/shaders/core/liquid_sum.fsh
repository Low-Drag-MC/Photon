#version 330 core

// How much liquid there is behind the surface, and what it is like: colours and foam of what is close to it count most.

#moj_import <photon:liquid_drop.glsl>

uniform sampler2D SamplerSceneDepth;
uniform sampler2D LiquidFront;
uniform mat4 ModelViewMat;

layout(location = 0) out vec4 colors;
layout(location = 1) out vec4 amounts;
layout(location = 2) out vec4 light;

float lattice(ivec3 at) {
    return float(liquid_mix(at) & 0xFFFFu) / 65535.0;
}

// they go where the drop goes, and are others in the next one
float bubbles(vec3 at) {
    ivec3 low = ivec3(floor(at));
    vec3 off = at - floor(at);
    off = off * off * (3.0 - 2.0 * off);
    vec4 across = vec4(mix(lattice(low), lattice(low + ivec3(1, 0, 0)), off.x), mix(lattice(low + ivec3(0, 1, 0)), lattice(low + ivec3(1, 1, 0)), off.x),
            mix(lattice(low + ivec3(0, 0, 1)), lattice(low + ivec3(1, 0, 1)), off.x), mix(lattice(low + ivec3(0, 1, 1)), lattice(low + ivec3(1, 1, 1)), off.x));
    vec2 along = mix(across.xz, across.yw, off.y);
    return mix(along.x, along.y, off.z);
}

void main() {
    vec2 pixel = gl_FragCoord.xy / LiquidScale;
    vec3 from = liquid_from();
    vec3 way = liquid_way();
    vec2 through;
    float off;
    if (!liquid_cross(from, way, through, off)) discard;
    float far = liquid_away(from + way * through.y);
    float near = liquid_away(from + way * through.x);
    // the farthest around it: some pixels of the front may be next to something close
    vec2 apart = 0.25 / LiquidScale / vec2(textureSize(SamplerSceneDepth, 0));
    vec2 seen = liquid_inWindow(pixel, SamplerSceneDepth);
    float deepest = max(max(texture(SamplerSceneDepth, seen + apart).r, texture(SamplerSceneDepth, seen - apart).r),
            max(texture(SamplerSceneDepth, seen + vec2(apart.x, -apart.y)).r, texture(SamplerSceneDepth, seen + vec2(-apart.x, apart.y)).r));
    float world = liquid_undepth(deepest);
    if (near >= world) discard;
    // the pixels of the front that this one covers
    ivec2 corner = ivec2(gl_FragCoord.xy) * 2;
    vec4 fronts = vec4(texelFetch(LiquidFront, corner, 0).r, texelFetch(LiquidFront, corner + ivec2(1, 0), 0).r,
            texelFetch(LiquidFront, corner + ivec2(0, 1), 0).r, texelFetch(LiquidFront, corner + ivec2(1, 1), 0).r);
    fronts = mix(fronts, vec4(1e9), lessThanEqual(fronts, vec4(0.0)));
    float front = min(min(fronts.x, fronts.y), min(fronts.z, fronts.w));
    float inside = 1.0 - off;
    float weight = inside * inside * exp(-max(near - front, 0.0) / (1.5 * drop.w));
    float much = (through.y - through.x) * clamp((world - near) / max(far - near, 1e-5), 0.0, 1.0) * dropRest.x;
    colors = vec4(dropColor.rgb * weight, weight);
    amounts = vec4(much, dropRest.z * weight, dropRest.w * weight, dropColor.a * weight);
    float froth = 0.0;
    if (dropRest.z > 0.01) {
        vec3 inside_ = (from + way * through.x - drop.xyz) * mat3(ModelViewMat) / drop.w;
        froth = bubbles(inside_ * 2.6 + dropRest.y * vec3(97.0, 61.0, 83.0)) * dropRest.z * weight;
    }
    light = vec4(dropLight.xy * weight, froth, 0.0);
}
