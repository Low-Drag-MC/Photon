#version 430

// Who comes before and after a particle on its ribbon. STRIP_LIST puts down what the particles are sorted by, and once
// they are, STRIP_LINK tells each of them. See StripData.
layout(local_size_x = 64) in;

layout(std430, binding = 0) buffer Order {
    uint count;
    uint unused0;
    uint unused1;
    uint unused2;
    // ribbon, place, slot
    uvec4 order[];
};

#ifdef STRIP_LIST

layout(std430, binding = 1) readonly buffer Attributes { uint attributes[]; };
layout(std430, binding = 2) readonly buffer Lists { uint lists[]; };
layout(std430, binding = 3) readonly buffer State {
    uvec4 initGroups;
    uvec4 updateGroups;
    uint alive;
    uint dead;
    uint list;
};

layout(std140, binding = 0) uniform Settings {
    uint capacity;
    uint stride;
    // words into a particle, below zero for what it has not
    int stripAt;
    int positionAt;
    int idAt;
    // whether the step is through
    int after;
};

void main() {
    uint n = gl_GlobalInvocationID.x;
    if (n >= (after != 0 ? alive : updateGroups.w)) return;
    uint entry = lists[capacity * (1u + (after != 0 ? list : list ^ 1u)) + n];
    if (entry >> 24u >= 254u) return;
    uint slot = entry & 0xFFFFFFu, from = slot * stride;
    uint place = idAt < 0 ? slot : attributes[from + uint(idAt)];
    if (positionAt >= 0) {
        // bits that order like the floats do, below zero too
        uint bits = attributes[from + uint(positionAt)];
        place = bits ^ ((bits >> 31u) != 0u ? 0xFFFFFFFFu : 0x80000000u);
    }
    order[atomicAdd(count, 1u)] = uvec4(stripAt < 0 ? 0u : attributes[from + uint(stripAt)], place, slot, 0u);
}

#endif
#ifdef STRIP_LINK

layout(std430, binding = 1) writeonly buffer Links { uint links[]; };

/** The first in the range that is on a later ribbon, or else on none before this one. */
uint bound(uint strip, bool later, uint lo, uint hi) {
    while (lo < hi) {
        uint middle = (lo + hi) / 2u;
        uint other = order[middle].x;
        if (later ? other <= strip : other < strip) lo = middle + 1u;
        else hi = middle;
    }
    return lo;
}

void main() {
    uint n = gl_GlobalInvocationID.x;
    if (n >= count) return;
    uint strip = order[n].x;
    uint first = bound(strip, false, 0u, n), end = bound(strip, true, n + 1u, count);
    uint at = order[n].z * STRIP_WORDS;
    links[at] = n > first ? order[n - 1u].z : 0xFFFFFFFFu;
    links[at + 1u] = n + 1u < end ? order[n + 1u].z : 0xFFFFFFFFu;
    links[at + 2u] = order[first].z;
    links[at + 3u] = order[end - 1u].z;
    links[at + 4u] = n - first;
    links[at + 5u] = end - first;
}

#endif
