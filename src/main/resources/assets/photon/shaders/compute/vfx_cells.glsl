#version 430

// Copies some of the words of every cell of a grid, as they are before a pass, so that each can look at the others
// while they change.
layout(local_size_x = 64) in;

layout(std430, binding = 0) writeonly buffer Target { uint target[]; };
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
    // what positions are off by, but for those of cells just born
    vec3 shift;
    int cells;
    int stride;
    int wide;
    // the first word of a copy to fill in, and how many
    int first;
    int count;
    // where in a cell each comes from, with the axis it lies on from 1 to 3 in the upper byte if it is part of a position
    ivec4 words[16];
};

void main() {
    int n = int(gl_GlobalInvocationID.x);
    if (n >= cells) return;
    bool shifted = shift != vec3(0.0) && lists[cells * (1 + int(list ^ 1u)) + n] >> 24u == 0u;
    for (int i = 0; i < count; i++) {
        int from = words[i >> 2][i & 3];
        uint word = attributes[n * stride + (from & 0xFFFFFF)];
        int axis = from >> 24;
        if (shifted && axis > 0) word = floatBitsToUint(uintBitsToFloat(word) + shift[axis - 1]);
        target[n * wide + first + i] = word;
    }
}
