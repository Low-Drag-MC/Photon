#version 430

// Copies the particles of a system as they are before a pass, so that each can look at the others while they change.
// A slot's stamp is the step it was last copied in: with any other, there is no particle.
layout(local_size_x = 64) in;

layout(std430, binding = 0) writeonly buffer Snapshot { uint snapshot[]; };
layout(std430, binding = 1) readonly buffer Attributes { uint attributes[]; };
layout(std430, binding = 2) readonly buffer Lists { uint lists[]; };
layout(std430, binding = 3) readonly buffer State {
    uvec4 initGroups;
    uvec4 updateGroups;
    uint alive;
    uint dead;
    uint list;
    uint state[];
};

layout(std140, binding = 0) uniform Settings {
    vec3 shift;
    uint capacity;
    // words into a particle where positions are, below zero for none
    ivec4 positions;
    uint stride;
};

void main() {
    uint n = gl_GlobalInvocationID.x;
    if (n >= updateGroups.w) return;
    uint entry = lists[capacity * (1u + (list ^ 1u)) + n];
    uint code = entry >> 24u;
    uint slot = entry & 0xFFFFFFu;
    bool living = code < 254u;
    snapshot[slot] = living ? state[STEPS] : 0u;
    if (!living) return;
    uint from = slot * stride, to = capacity + from;
    for (uint i = 0u; i < stride; i++) snapshot[to + i] = attributes[from + i];
    if (code != 0u || shift == vec3(0.0)) return;
    for (int i = 0; i < 4; i++) {
        if (positions[i] < 0) continue;
        for (int axis = 0; axis < 3; axis++) {
            uint at = uint(positions[i] + axis);
            snapshot[to + at] = floatBitsToUint(uintBitsToFloat(attributes[from + at]) + shift[axis]);
        }
    }
}
