// What a ray does with a drop, which is a ball drawn out or pressed flat along its axis.
#moj_import <photon:liquid_view.glsl>

flat in vec4 drop;
flat in vec4 axis;
flat in vec4 dropColor;
flat in vec4 dropRest;
flat in vec3 dropLight;
in vec3 onQuad;

// numbers that have nothing to do with each other for places next to each other
uint liquid_mix(ivec3 at) {
    uint h = uint(at.x) * 0x8DA6B343u ^ uint(at.y) * 0xD8163841u ^ uint(at.z) * 0xCB1AB31Fu;
    h = (h ^ h >> 13) * 0x9E3779B1u;
    h = (h ^ h >> 15) * 0x85EBCA77u;
    return h ^ h >> 13;
}

vec3 liquid_from() {
    return liquid_parallel() ? onQuad - RayAhead.xyz : RayEye.xyz;
}

vec3 liquid_way() {
    return liquid_parallel() ? RayAhead.xyz : normalize(onQuad - RayEye.xyz);
}

vec3 liquid_round(vec3 v) {
    return v + axis.xyz * (dot(v, axis.xyz) * (1.0 / axis.w - 1.0));
}

// where it goes in and out, and how far off the middle it passes; nothing when it misses
bool liquid_cross(vec3 from, vec3 way, out vec2 through, out float off) {
    vec3 o = liquid_round(from - drop.xyz) / drop.w;
    vec3 d = liquid_round(way) / drop.w;
    float a = dot(d, d);
    float b = dot(o, d);
    vec3 nearest = o - d * (b / a);
    off = dot(nearest, nearest);
    if (off >= 1.0) return false;
    float half_ = sqrt((1.0 - off) / a);
    through = vec2(-b / a - half_, -b / a + half_);
    return true;
}
