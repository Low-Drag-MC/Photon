#version 430
// Every slot of a particle system on its dead list, nothing alive, the spawners at their start.
// PV_CAPACITY, PV_WORDS (32-bit words of the state) come from the host.

layout(local_size_x = 64) in;

layout(std430, binding = 1) writeonly buffer PV_Lists { uint pv_lists[]; };
layout(std430, binding = 2) writeonly buffer PV_State { uint pv_state[]; };

void main() {
    uint n = gl_GlobalInvocationID.x;
    if (n < PV_CAPACITY) pv_lists[n] = n;
    // pv_dead, see KernelInterface
    if (n < PV_WORDS) pv_state[n] = n == 9u ? PV_CAPACITY : 0u;
}
