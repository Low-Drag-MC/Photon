#version 430

// Puts a pose whose normals are packed where the kernels that pick points of a surface look for it.
layout(local_size_x = 64) in;

layout(std430, binding = 0) readonly buffer Given { uint given[]; };
layout(std430, binding = 1) writeonly buffer Surface { uint surface[]; };

layout(std140, binding = 0) uniform Settings {
    // in words
    int from, to;
    int vertices;
};

void main() {
    uint vertex = gl_GlobalInvocationID.x;
    if (vertex >= uint(vertices)) return;
    uint at = uint(from) + vertex * 4u;
    uint target = uint(to) + vertex * 6u;
    surface[target] = given[at];
    surface[target + 1u] = given[at + 1u];
    surface[target + 2u] = given[at + 2u];
    uvec3 normal = floatBitsToUint(unpackSnorm4x8(given[at + 3u]).xyz);
    surface[target + 3u] = normal.x;
    surface[target + 4u] = normal.y;
    surface[target + 5u] = normal.z;
}
