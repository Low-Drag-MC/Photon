#moj_import <photon:vfx/common.glsl>

// Turning bodies. A spin is an axis as long as the turn about it is fast, in degrees a second.

// by how much of it the turn dies down in a second
vec4 pv_spun(vec4 q, vec3 spin, float loss, float dt) {
    float fast = length(spin);
    float time = loss > 1e-3 ? (1.0 - exp(-loss * dt)) / loss : dt;
    return fast < 1e-3 ? q : normalize(pv_multiply(pv_axisAngle(spin, fast * time), q));
}

// what a ball of that radius does that rolls along the ground and does not slip
vec3 pv_rolling(vec3 velocity, vec3 normal, float radius) {
    return radius > 1e-6 ? degrees(cross(normal, velocity) / radius) : vec3(0.0);
}

// the shortest turn from one direction to another
vec4 pv_between(vec3 from, vec3 to) {
    float c = dot(from, to);
    return c < -0.99999 ? vec4(pv_perpendicular(from), 0.0) : normalize(vec4(cross(from, to), 1.0 + c));
}

// The turn that lays a body on one of its sides: the side that is nearly down already, and a broad one sooner than a
// narrow one. A picture has only a front and a back.
vec4 pv_toLie(vec4 body, vec3 normal, vec3 size, bool picture) {
    mat3 axes = mat3(pv_rotate(body, vec3(1.0, 0.0, 0.0)), pv_rotate(body, vec3(0.0, 1.0, 0.0)), pv_rotate(body, vec3(0.0, 0.0, 1.0)));
    vec3 up = normal * axes;
    vec3 worth = abs(up) / max(abs(size), vec3(1e-3));
    int side = picture ? 2 : worth.x > max(worth.y, worth.z) ? 0 : worth.y > worth.z ? 1 : 2;
    return pv_between(axes[side] * (up[side] < 0.0 ? -1.0 : 1.0), normal);
}

vec4 pv_anyTurn(vec3 luck) {
    vec2 t = 6.28318531 * luck.yz;
    float a = sqrt(1.0 - luck.x), b = sqrt(luck.x);
    return vec4(a * sin(t.x), a * cos(t.x), b * sin(t.y), b * cos(t.y));
}
