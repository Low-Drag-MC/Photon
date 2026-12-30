// The particles of a liquid for the kernels that go over them. PS_AT_... is how many words into one a value is.
#moj_import <photon:vfx/liquid_grid.glsl>

layout(local_size_x = 64) in;

layout(std430, binding = 0) PS_ACCESS buffer PS_Attributes { uint ps_attributes[]; };
layout(std430, binding = 1) readonly buffer PS_Lists { uint ps_lists[]; };
layout(std430, binding = 2) readonly buffer PS_State {
    uvec4 ps_initGroups;
    uvec4 ps_updateGroups;
    uint ps_alive;
    uint ps_dead;
    uint ps_list;
};

float ps_read(int at) {
    return uintBitsToFloat(ps_attributes[at]);
}

vec3 ps_read3(int at) {
    return uintBitsToFloat(uvec3(ps_attributes[at], ps_attributes[at + 1], ps_attributes[at + 2]));
}

// Where the particle of this invocation begins, or -1. One just born goes its first way on its own.
int ps_particle() {
    uint n = gl_GlobalInvocationID.x;
    if (n >= ps_updateGroups.w) return -1;
    uint entry = ps_lists[PS_CAPACITY * (1u + (ps_list ^ 1u)) + n];
    return entry >> 24u == 0u ? int(entry * PS_STRIDE) : -1;
}

// Particles and what they carry along are along the axes of their space, a box in the world has its own.
#ifdef PS_OWN_AXES
#define PS_INTO_BOX(v) (mat3(ps_fromWorld) * (v))
#define PS_OUT_OF_BOX(v) (mat3(ps_toWorld) * (v))
#define PS_MATRIX_INTO_BOX(m) (mat3(ps_fromWorld) * (m) * mat3(ps_toWorld))
#define PS_MATRIX_OUT_OF_BOX(m) (mat3(ps_toWorld) * (m) * mat3(ps_fromWorld))
#else
#define PS_INTO_BOX(v) (v)
#define PS_OUT_OF_BOX(v) (v)
#define PS_MATRIX_INTO_BOX(m) (m)
#define PS_MATRIX_OUT_OF_BOX(m) (m)
#endif

vec3 ps_placeOf(int particle) {
    return (PS_INTO_BOX(ps_read3(particle + PS_AT_POSITION) + ps_shift) - ps_corner) / ps_cell;
}

// How much of its mass counts. More than a crowd in one place would be more than whole numbers can add up to, and of
// one just born nobody has counted yet how many are with it.
float ps_weight(int particle) {
    float density = ps_read(particle + PS_AT_DENSITY);
    return min(1.0, PS_CROWD / max(density > 0.0 ? density : float(ps_alive) * ps_mass, 1e-6));
}

// its velocity, with this turn's share of what the forces of the graph do to it in a step
vec3 ps_pushed(int particle) {
    return ps_limited(PS_INTO_BOX(ps_read3(particle + PS_AT_VELOCITY) + ps_read3(particle + PS_AT_PUSH) / float(ps_turns)) * ps_rate);
}
