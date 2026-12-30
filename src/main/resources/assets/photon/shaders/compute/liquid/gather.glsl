#version 430
// Has every particle take on what the nodes around it have come to, and moves it on.
#define PS_ACCESS
#moj_import <photon:vfx/liquid_particles.glsl>
#moj_import <photon:vfx/liquid_material.glsl>

layout(std430, binding = 4) readonly buffer PS_Nodes { vec4 ps_nodes[]; };
layout(binding = 48) uniform sampler3D ps_solid;

const float PS_SKIN = 1e-3;

void ps_write(int at, float value) {
    ps_attributes[at] = floatBitsToUint(value);
}

void ps_write3(int at, vec3 value) {
    uvec3 bits = floatBitsToUint(value);
    ps_attributes[at] = bits.x;
    ps_attributes[at + 1] = bits.y;
    ps_attributes[at + 2] = bits.z;
}

#moj_import <photon:vfx/liquid_deform.glsl>

vec4 ps_solidAt(vec3 at) {
    return texelFetch(ps_solid, clamp(ivec3(floor(at)), ivec3(0), ivec3(ps_size) - 1), 0);
}

bool ps_isWall(vec3 at) {
    float what = ps_solidAt(at).w;
    return what > 0.5 && what < 1.5;
}

// One axis after the other, so that what cannot go on along one still slides along the others.
vec3 ps_moved(vec3 from, inout vec3 velocity) {
    vec3 to = from + velocity;
    if (!ps_isWall(to)) return to;
    if (ps_isWall(from)) {
        vec3 out_ = ps_solidAt(from).xyz;
        velocity = ps_slide(velocity, out_);
        return from + velocity + out_ * 0.25;
    }
    vec3 at = from;
    for (int a = 0; a < 3; a++) {
        vec3 next = at;
        next[a] = to[a];
        if (ps_isWall(next)) {
            next[a] = velocity[a] > 0.0 ? floor(at[a]) + 1.0 - PS_SKIN : floor(at[a]) + PS_SKIN;
            velocity[a] = 0.0;
        }
        at = next;
    }
    return at;
}

void main() {
    int self = ps_particle();
    if (self < 0) return;
    vec3 place = ps_read3(self + PS_AT_POSITION);
    vec3 at = ps_placeOf(self);
    if (ps_turn == 0) ps_write3(self + PS_AT_PREVIOUS, place);
    vec3 velocity = ps_pushed(self);
    float density = 0.0;
    vec3 to;
    if (ps_isWithin(at)) {
        ivec3 first;
        vec3 shares[3];
        ps_shares(at, first, shares);
        velocity = vec3(0.0);
        mat3 change = mat3(0.0);
        vec3 fuller = vec3(0.0);
        for (int z = 0; z < 3; z++) for (int y = 0; y < 3; y++) for (int x = 0; x < 3; x++) {
            ivec3 cell = first + ivec3(x, y, z);
            vec4 flow = ps_nodes[ps_nodeAt(cell)] * (shares[x].x * shares[y].y * shares[z].z);
            velocity += flow.xyz;
            vec3 off = vec3(cell) + 0.5 - at;
            change += outerProduct(flow.xyz, off);
            fuller += flow.w * off;
            density += flow.w;
        }
        if (density > PS_CROWDED) density /= ps_weight(self);
        change *= 4.0;
        // where many are in one place they would drive each other apart ever faster without getting anywhere
        change *= min(1.0, 1.0 / max(length(vec3(length(change[0]), length(change[1]), length(change[2]))), 1e-6));
        ps_deform(self, change, density, fuller * 4.0);
        to = ps_moved(at, velocity);
        vec4 body = ps_solidAt(to);
        if (body.w > 1.5) {
            vec3 own = ps_solidVelocity(int(body.w + 0.5), ps_worldOf(to)) * ps_rate;
            velocity = own + ps_slide(velocity - own, body.xyz);
            to += body.xyz * 0.3;
        }
        // where it goes to is that much less full
        density *= clamp(1.0 - change[0][0] - change[1][1] - change[2][2], 0.5, 1.5);
        change = PS_MATRIX_OUT_OF_BOX(change) / ps_turnTime;
        ps_write3(self + PS_AT_CHANGE_X, change[0]);
        ps_write3(self + PS_AT_CHANGE_Y, change[1]);
        ps_write3(self + PS_AT_CHANGE_Z, change[2]);
    } else {
        to = at + velocity;
    }
    if (!ps_isWithin(to)) {
        if (ps_outside == PS_STAYS) {
            vec3 kept = clamp(to, vec3(1.0 + PS_SKIN), ps_size - 1.0 - PS_SKIN);
            velocity = mix(velocity, vec3(0.0), notEqual(kept, to));
            to = kept;
        } else if (ps_outside == PS_ENDS) {
            density = PS_GONE;
        }
    }
    velocity /= ps_rate;
    ps_write3(self + PS_AT_POSITION, PS_OUT_OF_BOX(ps_corner + to * ps_cell) - ps_shift);
    ps_write3(self + PS_AT_VELOCITY, PS_OUT_OF_BOX(velocity));
    ps_write(self + PS_AT_DENSITY, density);
}
