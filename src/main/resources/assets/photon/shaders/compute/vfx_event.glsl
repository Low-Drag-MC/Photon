#version 430
// Puts what code sent into a queue, next to what particles left there.
// PV_QUEUE_CAPACITY and PV_RECORD, the uints of a record, come from the host; see CompiledVFX.Queue.

layout(local_size_x = 64) in;

// how many, then for each how many births it asks for and its record
layout(std430, binding = 0) readonly buffer PV_Sent { uint pv_sent[]; };
layout(std430, binding = 1) buffer PV_Queue { uint pv_queue[]; };

void main() {
    uint n = gl_GlobalInvocationID.x;
    if (n >= pv_sent[0]) return;
    uint from = 1u + n * (PV_RECORD + 1u);
    uint record = atomicAdd(pv_queue[1], 1u);
    if (record >= PV_QUEUE_CAPACITY) return;
    uint to = 4u + PV_QUEUE_CAPACITY + record * PV_RECORD;
    for (uint i = 0u; i < PV_RECORD; i++) pv_queue[to + i] = pv_sent[from + 1u + i];
    uint copies = min(pv_sent[from], PV_QUEUE_CAPACITY);
    uint first = atomicAdd(pv_queue[0], copies);
    uint end = min(first + copies, PV_QUEUE_CAPACITY);
    for (uint i = first; i < end; i++) pv_queue[4u + i] = record;
}
