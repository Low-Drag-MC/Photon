#version 430
#moj_import <photon:vfx/neighbors.glsl>

// Finds every particle of a system its place in a grid without bounds: cells are lists that start in a table by hash.
// CROWD_CLEAR empties the table, CROWD_FILL has every particle put a copy of itself in. See neighbors.glsl.
layout(local_size_x = 64) in;

layout(std430, binding = 0) buffer Crowd {
    float cell;
    // the largest radius anything was looked for in since the last time
    uint wanted;
    uint buckets;
    // the radius of the largest particle
    uint largest;
    uint data[];
};

layout(std140, binding = 0) uniform Settings {
    vec3 shift;
    float firstCell;
    uint tableSize;
    uint capacity;
    uint stride;
    // words into a particle, below zero for what it has not
    int positionAt;
    int velocityAt;
    int sizeAt;
    int massAt;
    int scaleAt;
    int releasedAt;
};

#ifdef CROWD_CLEAR

void main() {
    uint i = gl_GlobalInvocationID.x;
    if (i == 0u) {
        float asked = uintBitsToFloat(wanted);
        cell = asked > 0.0 ? asked * 1.0001 : cell > 0.0 ? cell : max(firstCell, 1e-3);
        wanted = 0u;
        largest = 0u;
        buckets = tableSize;
    }
    if (i < tableSize) data[i] = PD_NOBODY;
}

#endif
#ifdef CROWD_FILL

layout(std430, binding = 1) readonly buffer Attributes { uint attributes[]; };
layout(std430, binding = 2) readonly buffer Lists { uint lists[]; };
layout(std430, binding = 3) readonly buffer State {
    uvec4 initGroups;
    uvec4 updateGroups;
    uint alive;
    uint dead;
    uint list;
};

vec3 read(uint at, int word) {
    return word < 0 ? vec3(0.0) : uintBitsToFloat(uvec3(attributes[at + word], attributes[at + word + 1], attributes[at + word + 2]));
}

void main() {
    uint n = gl_GlobalInvocationID.x;
    if (n >= updateGroups.w) return;
    uint entry = lists[capacity * (1u + (list ^ 1u)) + n];
    uint code = entry >> 24u;
    if (code == 255u) return;
    uint from = (entry & 0xFFFFFFu) * stride;
    vec3 position = read(from, positionAt) + (code == 0u ? shift : vec3(0.0));
    if (any(isnan(position)) || any(isinf(position))) return;
    vec3 velocity = read(from, velocityAt);
    float size = sizeAt < 0 ? 0.1 : uintBitsToFloat(attributes[from + sizeAt]);
    float mass = massAt < 0 ? 1.0 : uintBitsToFloat(attributes[from + massAt]);
    if (scaleAt >= 0) {
        vec3 scale = read(from, scaleAt);
        size *= pow(abs(scale.x * scale.y * scale.z), 1.0 / 3.0);
    }
    // what is held where it is does not give way
    if (releasedAt >= 0 && uintBitsToFloat(attributes[from + releasedAt]) < 0.0) mass = 6e4;
    uint radius = floatBitsToUint(max(size * 0.5, 0.0));
    if (radius > largest) atomicMax(largest, radius);

    uint at = tableSize + n * PD_CROWD_WORDS;
    data[at] = floatBitsToUint(position.x);
    data[at + 1u] = floatBitsToUint(position.y);
    data[at + 2u] = floatBitsToUint(position.z);
    data[at + 4u] = floatBitsToUint(velocity.x);
    data[at + 5u] = floatBitsToUint(velocity.y);
    data[at + 6u] = floatBitsToUint(velocity.z);
    data[at + 7u] = packHalf2x16(vec2(size * 0.5, mass));
    data[at + 3u] = atomicExchange(data[pd_bucket(ivec3(floor(position / cell)), tableSize)], n);
}

#endif
