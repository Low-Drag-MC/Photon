uint pv_hash(uint v) {
    uint s = v * 747796405u + 2891336453u;
    uint w = ((s >> ((s >> 28u) + 4u)) ^ s) * 277803737u;
    return (w >> 22u) ^ w;
}

uvec3 pv_hash3(uvec3 v) {
    v = v * 1664525u + 1013904223u;
    v.x += v.y * v.z;
    v.y += v.z * v.x;
    v.z += v.x * v.y;
    v ^= v >> 16u;
    v.x += v.y * v.z;
    v.y += v.z * v.x;
    v.z += v.x * v.y;
    return v;
}

float pv_unit(uint bits) {
    return float(bits >> 8u) * (1.0 / 16777216.0);
}

// by its bits: drivers turn !(a < b) into a >= b, and isnan into false
bool pv_isNaN(float x) {
    return (floatBitsToUint(x) & 0x7FFFFFFFu) > 0x7F800000u;
}

// a direction without a direction is up, not NaN
vec3 pv_direction(vec3 v) {
    float l = length(v);
    return l > 1e-12 ? v / l : vec3(0.0, 1.0, 0.0);
}

vec3 pv_nonzero(vec3 v) {
    return mix(v, vec3(1e-6), lessThan(abs(v), vec3(1e-6)));
}

vec3 pv_perpendicular(vec3 n) {
    return normalize(abs(n.y) < 0.99 ? cross(n, vec3(0.0, 1.0, 0.0)) : cross(n, vec3(1.0, 0.0, 0.0)));
}

vec3 pv_onSphere(float a, float b) {
    float y = 1.0 - 2.0 * b;
    float r = sqrt(max(0.0, 1.0 - y * y));
    float t = 6.28318531 * a;
    return vec3(r * cos(t), y, r * sin(t));
}

vec4 pv_multiply(vec4 a, vec4 b) {
    return vec4(a.w * b.xyz + b.w * a.xyz + cross(a.xyz, b.xyz), a.w * b.w - dot(a.xyz, b.xyz));
}

vec4 pv_conjugate(vec4 q) {
    return vec4(-q.xyz, q.w);
}

vec3 pv_rotate(vec4 q, vec3 v) {
    return v + 2.0 * cross(q.xyz, cross(q.xyz, v) + q.w * v);
}

// roll, then pitch, then yaw
vec4 pv_euler(vec3 degrees) {
    vec3 h = radians(degrees) * 0.5;
    vec3 s = sin(h);
    vec3 c = cos(h);
    return pv_multiply(vec4(0.0, s.y, 0.0, c.y), pv_multiply(vec4(s.x, 0.0, 0.0, c.x), vec4(0.0, 0.0, s.z, c.z)));
}

vec4 pv_axisAngle(vec3 axis, float degrees) {
    float h = radians(degrees) * 0.5;
    return vec4(pv_direction(axis) * sin(h), cos(h));
}

// of a matrix whose columns are three axes at right angles
vec4 pv_fromAxes(vec3 x, vec3 y, vec3 z) {
    float t = x.x + y.y + z.z;
    vec4 q;
    if (t > 0.0) {
        q = vec4(y.z - z.y, z.x - x.z, x.y - y.x, t + 1.0);
    } else if (x.x > y.y && x.x > z.z) {
        q = vec4(1.0 + x.x - y.y - z.z, x.y + y.x, z.x + x.z, y.z - z.y);
    } else if (y.y > z.z) {
        q = vec4(x.y + y.x, 1.0 + y.y - x.x - z.z, y.z + z.y, z.x - x.z);
    } else {
        q = vec4(z.x + x.z, y.z + z.y, 1.0 + z.z - x.x - y.y, x.y - y.x);
    }
    return normalize(q);
}

vec4 pv_turnOf(mat4 matrix) {
    return pv_fromAxes(pv_direction(matrix[0].xyz), pv_direction(matrix[1].xyz), pv_direction(matrix[2].xyz));
}

// one that does not turn anything where there is none
vec4 pv_unitTurn(vec4 q) {
    float l = length(q);
    return l > 1e-12 ? q / l : vec4(0.0, 0.0, 0.0, 1.0);
}

// z towards forward, y as near to up as that allows
vec4 pv_look(vec3 forward, vec3 up) {
    vec3 z = pv_direction(forward);
    vec3 x = cross(up, z);
    x = dot(x, x) > 1e-10 ? normalize(x) : pv_perpendicular(z);
    return pv_fromAxes(x, cross(z, x), z);
}

// y along the axis, z as near to towards as that allows
vec4 pv_lookAround(vec3 axis, vec3 towards) {
    vec3 y = pv_direction(axis);
    vec3 x = cross(y, towards);
    x = dot(x, x) > 1e-10 ? normalize(x) : pv_perpendicular(y);
    return pv_fromAxes(x, y, cross(x, y));
}

// n points spread out more evenly than random ones, whatever n
vec3 pv_even(uint n) {
    uvec3 bits = (n + 1u) * uvec3(3518319155u, 2882110345u, 2360945575u);
    return vec3(pv_unit(bits.x), pv_unit(bits.y), pv_unit(bits.z));
}

// a direction up to so many degrees away from the axis, evenly over the sphere
vec3 pv_cone(vec3 axis, float degrees, vec2 u) {
    float c = mix(1.0, cos(radians(clamp(degrees, 0.0, 180.0))), u.x);
    float s = sqrt(max(0.0, 1.0 - c * c));
    float t = 6.28318531 * u.y;
    vec3 x = pv_perpendicular(axis);
    return normalize(axis * c + (x * cos(t) + cross(axis, x) * sin(t)) * s);
}
