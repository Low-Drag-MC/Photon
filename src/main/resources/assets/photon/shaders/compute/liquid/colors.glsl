#version 430
// Has every particle leave its colour with the nodes around it, or take on some of what they have come to.
#ifdef PS_TAKES
#define PS_ACCESS
#else
#define PS_ACCESS readonly
#endif
#moj_import <photon:vfx/liquid_particles.glsl>

#ifdef PS_TAKES
layout(std430, binding = 4) readonly buffer PS_Given { int ps_given[]; };
#elif defined(PS_PAIRS)
layout(std430, binding = 4) buffer PS_Given { int64_t ps_given[]; };
#else
layout(std430, binding = 4) buffer PS_Given { int ps_given[]; };
#endif

void main() {
    int self = ps_particle();
    if (self < 0) return;
    // the turn is over, and its shift is in there already
    vec3 at = ps_placeOf(self);
    if (!ps_isWithin(at)) return;
    vec3 color = clamp(ps_read3(self + PS_AT_COLOR), vec3(0.0), vec3(64.0));
    float mass = ps_mass * ps_weight(self);
    ivec3 first;
    vec3 shares[3];
    ps_shares(at, first, shares);
    vec4 sum = vec4(0.0);
    for (int z = 0; z < 3; z++) for (int y = 0; y < 3; y++) for (int x = 0; x < 3; x++) {
        int node = ps_nodeAt(first + ivec3(x, y, z)) * 4;
        float share = shares[x].x * shares[y].y * shares[z].z;
#ifdef PS_TAKES
        sum += vec4(ps_given[node], ps_given[node + 1], ps_given[node + 2], ps_given[node + 3]) * share;
#else
        ivec4 given = ivec4(round(vec4(color, 1.0) * (share * mass * PS_UNIT)));
#ifdef PS_PAIRS
        // none of them is ever below zero
        atomicAdd(ps_given[node / 2], (int64_t(given.y) << 32) + int64_t(given.x));
        atomicAdd(ps_given[node / 2 + 1], (int64_t(given.w) << 32) + int64_t(given.z));
#else
        atomicAdd(ps_given[node], given.x);
        atomicAdd(ps_given[node + 1], given.y);
        atomicAdd(ps_given[node + 2], given.z);
        atomicAdd(ps_given[node + 3], given.w);
#endif
#endif
    }
#ifdef PS_TAKES
    if (sum.w <= 0.0) return;
    uvec3 bits = floatBitsToUint(mix(color, sum.rgb / sum.w, ps_mixing));
    ps_attributes[self + PS_AT_COLOR] = bits.x;
    ps_attributes[self + PS_AT_COLOR + 1] = bits.y;
    ps_attributes[self + PS_AT_COLOR + 2] = bits.z;
#endif
}
