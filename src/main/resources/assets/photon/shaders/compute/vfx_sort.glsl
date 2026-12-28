#version 430
// Sorts the first pv_count items of a buffer, SORT_WORDS uints each, by the first uint, then the next, ascending. A bitonic network in its flipped form, where every
// comparison leaves the smaller item at the lower index: one past the end counts as larger than any, so it never has
// to be there, and the count may be known to the GPU alone. Replaceable: only GpuSort knows it is a network.
//
// SORT_PREPARE, SORT_LOCAL, SORT_FLIP, SORT_DISPERSE or SORT_LOCAL_DISPERSE picks the kernel.

#if SORT_WORDS == 2
#define SORT_ITEM uvec2
#else
#define SORT_ITEM uvec4
#endif
#define SORT_THREADS 256u
#define SORT_BLOCK 512u

layout(std430, binding = 0) buffer PV_Order {
    uint pv_count;
    uint pv_orderUnused0;
    uint pv_orderUnused1;
    uint pv_orderUnused2;
    SORT_ITEM pv_order[];
};

bool pv_after(SORT_ITEM a, SORT_ITEM b) {
#if SORT_WORDS == 2
    return a.x > b.x || (a.x == b.x && a.y > b.y);
#else
    return a.x != b.x ? a.x > b.x : a.y != b.y ? a.y > b.y : a.z != b.z ? a.z > b.z : a.w > b.w;
#endif
}

#ifdef SORT_PREPARE

// Group counts, three uints each: one for what is done in blocks, then for each level k, merging runs of
// SORT_BLOCK << k items, one for its comparisons across the runs and one for finishing it in blocks. One invocation
// writes the first and one each level: NVIDIA's compiler refuses the loop once it unrolls it.
layout(local_size_x = 1) in;
layout(std430, binding = 1) writeonly buffer PV_SortGroups { uint pv_groups[]; };

void pv_group(uint at, uint count) {
    pv_groups[at * 3u] = count;
    pv_groups[at * 3u + 1u] = 1u;
    pv_groups[at * 3u + 2u] = 1u;
}

void main() {
    uint blocks = (pv_count + SORT_BLOCK - 1u) / SORT_BLOCK;
    uint n = gl_WorkGroupID.x;
    if (n == 0u) {
        pv_group(0u, blocks);
        return;
    }
    uint k = n - 1u;
    bool needed = pv_count > (SORT_BLOCK << k);
    // whole runs: the comparisons of a flip start at both ends of one
    uint run = SORT_BLOCK << (k + 1u);
    uint pairs = needed ? (pv_count + run - 1u) / run * run : 0u;
    pv_group(1u + k * 2u, pairs / 2u / SORT_THREADS);
    pv_group(2u + k * 2u, needed ? blocks : 0u);
}

#elif defined(SORT_LOCAL) || defined(SORT_LOCAL_DISPERSE)

layout(local_size_x = 256) in;
shared SORT_ITEM pv_block[SORT_BLOCK];

void pv_compare(uint a, uint b) {
    if (pv_after(pv_block[a], pv_block[b])) {
        SORT_ITEM t = pv_block[a];
        pv_block[a] = pv_block[b];
        pv_block[b] = t;
    }
}

void pv_disperse(uint t, uint h) {
    for (; h > 1u; h >>= 1u) {
        barrier();
        uint q = t / (h >> 1u) * h;
        uint o = t % (h >> 1u);
        pv_compare(q + o, q + o + (h >> 1u));
    }
}

void main() {
    uint t = gl_LocalInvocationID.x;
    uint base = gl_WorkGroupID.x * SORT_BLOCK;
    for (uint i = t; i < SORT_BLOCK; i += SORT_THREADS) {
        pv_block[i] = base + i < pv_count ? pv_order[base + i] : SORT_ITEM(0xFFFFFFFFu);
    }
#ifdef SORT_LOCAL
    for (uint h = 2u; h <= SORT_BLOCK; h <<= 1u) {
        barrier();
        uint q = t / (h >> 1u) * h;
        uint o = t % (h >> 1u);
        pv_compare(q + o, q + h - 1u - o);
        pv_disperse(t, h >> 1u);
    }
#else
    pv_disperse(t, SORT_BLOCK);
#endif
    barrier();
    for (uint i = t; i < SORT_BLOCK; i += SORT_THREADS) {
        if (base + i < pv_count) pv_order[base + i] = pv_block[i];
    }
}

#else

// One comparison per invocation across runs of pv_run items.
layout(local_size_x = 256) in;
layout(std140, binding = 0) uniform PV_Sort { uint pv_run; };

void main() {
    uint t = gl_GlobalInvocationID.x;
    uint half_ = pv_run >> 1u;
    uint q = t / half_ * pv_run;
    uint o = t % half_;
#ifdef SORT_FLIP
    uint a = q + o;
    uint b = q + pv_run - 1u - o;
#else
    uint a = q + o;
    uint b = q + o + half_;
#endif
    if (b >= pv_count) return;
    SORT_ITEM x = pv_order[a];
    SORT_ITEM y = pv_order[b];
    if (pv_after(x, y)) {
        pv_order[a] = y;
        pv_order[b] = x;
    }
}

#endif
