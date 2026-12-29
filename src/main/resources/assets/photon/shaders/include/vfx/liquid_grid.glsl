// For the kernels that move a liquid on. They count in cells and in turns, of which a step has as many as it needs:
// a velocity is in cells a turn. A node of the grid is the middle of a cell and has the number of the cell.
#moj_import <photon:vfx/common.glsl>

bool ps_isOuter(ivec3 c) {
    return any(lessThan(c, ivec3(1))) || any(greaterThan(c, ivec3(ps_size) - 2));
}

// where all the nodes a particle deals with are there
bool ps_isWithin(vec3 at) {
    return all(greaterThanEqual(at, vec3(1.0))) && all(lessThan(at, ps_size - 1.0));
}

// a cell and the 26 around it
ivec3 ps_offset(int i) {
    return ivec3(i % 3, i / 3 % 3, i / 9) - 1;
}

const int PS_NO_MIRROR = 13;
const int PS_CORNER = 27;

int ps_nodeAt(ivec3 c) {
    return ((c.z * int(ps_size.y) + c.y) * int(ps_size.x) + c.x);
}

vec3 ps_worldOf(vec3 at) {
    return (ps_toWorld * vec4(ps_corner + at * ps_cell, 1.0)).xyz;
}

// how much a particle has to do with the nodes of its own cell and of the two next to it, along each axis
void ps_shares(vec3 at, out ivec3 first, out vec3 shares[3]) {
    vec3 cell = floor(at);
    vec3 off = at - cell - 0.5;
    first = ivec3(cell) - 1;
    shares[0] = 0.5 * (0.5 - off) * (0.5 - off);
    shares[1] = 0.75 - off * off;
    shares[2] = 0.5 * (0.5 + off) * (0.5 + off);
}

vec3 ps_limited(vec3 velocity) {
    float fast = length(velocity);
    return pv_isNaN(fast) ? vec3(0.0) : fast > PS_FASTEST ? velocity * (PS_FASTEST / fast) : velocity;
}

// What is left of a velocity against something with this normal: it slides along, the slower the harder it is pressed
// against it. Without a normal it is stuck in there.
vec3 ps_slide(vec3 velocity, vec3 normal) {
    if (dot(normal, normal) < 0.25) return vec3(0.0);
    float into = dot(velocity, normal);
    if (into >= 0.0) return velocity;
    vec3 along = velocity - normal * into;
    float fast = length(along);
    float held = -into * ps_friction;
    return fast > held ? along * (1.0 - held / fast) : vec3(0.0);
}
