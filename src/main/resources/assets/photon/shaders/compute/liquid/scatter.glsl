#version 430
// Has every particle give the nodes around it its share of mass and momentum, and of what the pressure and the other
// stresses in it push them with (MLS-MPM: Hu et al. 2018, on top of APIC: Jiang et al. 2015).
#define PS_ACCESS readonly
#moj_import <photon:vfx/liquid_particles.glsl>
#moj_import <photon:vfx/liquid_material.glsl>

#ifdef PS_PAIRS
layout(std430, binding = 4) buffer PS_Given { int64_t ps_given[]; };
#else
layout(std430, binding = 4) buffer PS_Given { int ps_given[]; };
#endif

void main() {
    int self = ps_particle();
    if (self < 0) return;
    vec3 at = ps_placeOf(self);
    if (!ps_isWithin(at)) return;
    vec3 velocity = ps_pushed(self);
    mat3 change = PS_MATRIX_INTO_BOX(mat3(ps_read3(self + PS_AT_CHANGE_X), ps_read3(self + PS_AT_CHANGE_Y), ps_read3(self + PS_AT_CHANGE_Z))) * ps_turnTime;
    mat3 spread = change + ps_stress(self, change);

    float mass = ps_mass * ps_weight(self);

    ivec3 first;
    vec3 shares[3];
    ps_shares(at, first, shares);
    for (int z = 0; z < 3; z++) for (int y = 0; y < 3; y++) for (int x = 0; x < 3; x++) {
        ivec3 cell = first + ivec3(x, y, z);
        float share = shares[x].x * shares[y].y * shares[z].z * mass;
        ivec4 given = ivec4(round(vec4(velocity + spread * (vec3(cell) + 0.5 - at), 1.0) * share * vec4(vec3(PS_FINE), PS_UNIT)));
#ifdef PS_PAIRS
        int node = ps_nodeAt(cell) * 2;
        atomicAdd(ps_given[node], (int64_t(given.y) << 32) + int64_t(given.x));
        atomicAdd(ps_given[node + 1], (int64_t(given.w) << 32) + int64_t(given.z));
#else
        int node = ps_nodeAt(cell) * 4;
        atomicAdd(ps_given[node], given.x);
        atomicAdd(ps_given[node + 1], given.y);
        atomicAdd(ps_given[node + 2], given.z);
        atomicAdd(ps_given[node + 3], given.w);
#endif
    }
}
