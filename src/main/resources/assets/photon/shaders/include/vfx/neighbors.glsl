#moj_import <photon:vfx/common.glsl>

// Particles close to each other. A copy of each: where it is, the next one of its cell, its velocity, its radius and mass.
const uint PD_CROWD_WORDS = 8u;
const uint PD_NOBODY = 0xFFFFFFFFu;

uint pd_bucket(ivec3 cell, uint buckets) {
    uvec3 h = pv_hash3(uvec3(cell));
    return (h.x ^ h.y ^ h.z) & (buckets - 1u);
}

// The cells of a box, the own one first and the others all over the place: whoever stops early has looked to no side more
// than to the others.
struct PD_Cells {
    ivec3 from;
    ivec3 size;
    int count;
    int first;
    int stride;
};

PD_Cells pd_cells(ivec3 lo, ivec3 hi, ivec3 own, uint who) {
    PD_Cells cells;
    cells.from = lo;
    cells.size = max(hi - lo + 1, 1);
    cells.count = cells.size.x * cells.size.y * cells.size.z;
    ivec3 at = clamp(own - lo, ivec3(0), cells.size - 1);
    cells.first = at.x + (at.y + at.z * cells.size.y) * cells.size.x;
    // sizes go up to 5: a prime above that meets every cell once
    const int[8] PRIMES = int[8](7, 11, 13, 17, 19, 23, 29, 31);
    uint any = pv_hash(who);
    cells.stride = PRIMES[any & 7u] % cells.count;
    if ((any & 8u) != 0u) cells.stride = cells.count - cells.stride;
    return cells;
}

ivec3 pd_cell(PD_Cells cells, int n) {
    int i = (cells.first + n * cells.stride) % cells.count;
    return cells.from + ivec3(i % cells.size.x, i / cells.size.x % cells.size.y, i / (cells.size.x * cells.size.y));
}

struct PD_Crowd {
    int count;
    // sums over them
    vec3 positions;
    vec3 velocities;
    // away from each, the more the closer it is
    vec3 away;
    vec3 nearest;
    float distance;
};

struct PD_Push {
    vec3 move;
    vec3 kick;
    int count;
};

// apart, also when they are in the very same place
vec3 pd_apart(vec3 way, float distance, uint self, uint other) {
    if (distance > 1e-6) return way / distance;
    vec3 any = pv_onSphere(pv_unit(pv_hash(min(self, other))), pv_unit(pv_hash(max(self, other) + 77u)));
    return self < other ? any : -any;
}
