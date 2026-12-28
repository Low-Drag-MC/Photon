#version 430
// Copies living particles to where they are read from: all of them, or a share that stays the same while they live.
// PV_CAPACITY, PV_STRIDE (32-bit words of a particle) and PV_ROWS come from the host.

layout(local_size_x = 64) in;

layout(std430, binding = 0) readonly buffer PV_Attributes { uint pv_attributes[]; };
layout(std430, binding = 1) readonly buffer PV_Lists { uint pv_lists[]; };
layout(std430, binding = 2) readonly buffer PV_State { uint pv_state[]; };
layout(std430, binding = 3) buffer PV_Gathered {
    uint pv_count;
    uint pv_of;
    // a slot, then the particle in it
    uint pv_rows[];
};

void main() {
    uint n = gl_GlobalInvocationID.x;
    // pv_alive and pv_list, see KernelInterface
    uint alive = pv_state[8];
    if (n == 0u) pv_of = alive;
    if (n >= alive) return;
    uint slot = pv_lists[PV_CAPACITY * (1u + pv_state[10]) + n];
    uint every = 1u;
    while (alive > every * PV_ROWS) every *= 2u;
    if ((slot * 0x9E3779B9u >> 12) % every != 0u) return;
    uint row = atomicAdd(pv_count, 1u);
    if (row >= PV_ROWS) return;
    uint to = row * (PV_STRIDE + 1u);
    pv_rows[to] = slot;
    for (uint i = 0u; i < PV_STRIDE; i++) pv_rows[to + 1u + i] = pv_attributes[slot * PV_STRIDE + i];
}
