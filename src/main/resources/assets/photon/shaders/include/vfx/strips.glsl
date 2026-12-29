#moj_import <photon:vfx/common.glsl>

// Ways from one place to another, what throws a strip off them, and strips that stand. `t` is how far along, 0..1, and
// `way` which way it goes there.

vec3 pv_straight(vec3 a, vec3 b, float t, out vec3 way) {
    way = b - a;
    return mix(a, b, t);
}

// `rise` is how far the middle is off the straight line
vec3 pv_arc(vec3 a, vec3 b, vec3 rise, float t, out vec3 way) {
    way = b - a + rise * (4.0 - 8.0 * t);
    return mix(a, b, t) + rise * (4.0 * t * (1.0 - t));
}

// starts towards p and comes in from q
vec3 pv_bezier(vec3 a, vec3 p, vec3 q, vec3 b, float t, out vec3 way) {
    float s = 1.0 - t;
    way = (p - a) * (s * s) + (q - p) * (2.0 * s * t) + (b - q) * (t * t);
    // two of them in one place have it stand still there
    if (dot(way, way) < 1e-12) way = b - a;
    return a * (s * s * s) + p * (3.0 * s * s * t) + q * (3.0 * s * t * t) + b * (t * t * t);
}

// from b to c, on as it came from a and on to d
vec3 pv_through(vec3 a, vec3 b, vec3 c, vec3 d, float t, out vec3 way) {
    return pv_bezier(b, b + (c - a) / 6.0, c - (d - b) / 6.0, c, t, way);
}

// where on a full turn, for a number that goes on counting: what ends a turn is its end, not the beginning of the next
float pv_turn(float t) {
    return t > 0.0 ? t - ceil(t) + 1.0 : fract(t);
}

// around a rectangle, both from -0.5 to 0.5, evenly for its sides
vec2 pv_rim(vec2 size, float t) {
    vec2 s = abs(size);
    float at = clamp(t, 0.0, 1.0) * 2.0 * (s.x + s.y);
    vec2 p = at <= s.x ? vec2(at, 0.0) : at <= s.x + s.y ? vec2(s.x, at - s.x) : at <= 2.0 * s.x + s.y ? vec2(2.0 * s.x + s.y - at, s.y)
            : vec2(0.0, 2.0 * (s.x + s.y) - at);
    return p / max(s, 1e-6) - 0.5;
}

// bends of all sizes between -1 and 1 on each axis, half as large and twice as many each time when roughness is 0.5
vec3 pv_jag(uvec2 key, float at, int octaves, float roughness, bool rounded) {
    vec3 sum = vec3(0.0);
    float weight = 1.0, all = 0.0;
    for (int n = 0; n < clamp(octaves, 1, 8); n++) {
        float low = floor(at);
        float part = at - low;
        if (rounded) part = part * part * (3.0 - 2.0 * part);
        uvec3 cell = uvec3(uint(int(low)), key.x + uint(n) * 0x9E3779B9u, key.y);
        uvec3 a = pv_hash3(cell), b = pv_hash3(cell + uvec3(1u, 0u, 0u));
        sum += mix(vec3(pv_unit(a.x), pv_unit(a.y), pv_unit(a.z)), vec3(pv_unit(b.x), pv_unit(b.y), pv_unit(b.z)), part) * (2.0 * weight) - weight;
        all += weight;
        weight *= max(roughness, 0.0);
        // not twice as many, or the bends would all share the corners of the largest
        at = at * 2.17 + 3.7;
    }
    return sum / all;
}

// a direction that leaves `way` under an angle, in degrees, to the side that `luck` picks
vec3 pv_leave(vec3 way, float angle, float luck) {
    vec3 x = pv_perpendicular(way);
    float a = radians(angle), t = 6.28318531 * luck;
    return way * cos(a) + (x * cos(t) + cross(way, x) * sin(t)) * sin(a);
}

// the same within the plane that `normal` stands on, to the left or to the right
vec3 pv_leaveFlat(vec3 way, vec3 normal, float angle, float luck) {
    vec3 n = pv_direction(normal);
    vec3 flat_ = way - n * dot(way, n);
    flat_ = dot(flat_, flat_) > 1e-8 ? normalize(flat_) : pv_perpendicular(n);
    float a = radians(luck < 0.5 ? angle : -angle);
    return flat_ * cos(a) + cross(n, flat_) * sin(a);
}

// what a weight on a spring does in `dt`, however long that is: so many swings a second, dying down the sooner the
// closer `damping` is to 1
void pv_swing(inout vec3 at, inout vec3 speed, vec3 rest, float swings, float damping, float dt) {
    float w = 6.28318531 * max(swings, 0.0);
    if (w <= 0.0) {
        at += speed * dt;
        return;
    }
    float d = clamp(damping, 0.0, 0.999) * w;
    float f = sqrt(w * w - d * d);
    vec3 y = at - rest, b = (speed + d * y) / f;
    float c = cos(f * dt), s = sin(f * dt), left = exp(-d * dt);
    at = rest + (y * c + b * s) * left;
    speed = ((b * f - y * d) * c - (b * d + y * f) * s) * left;
}

// a stalk of length 1 bent into an arc by `angle` at its tip: sideways and up at `t`
vec2 pv_bent(float angle, float t) {
    return angle < 1e-3 ? vec2(0.5 * angle * t * t, t) : vec2(1.0 - cos(angle * t), sin(angle * t)) / angle;
}

// a direction for two numbers in 0..1 out of a view so many radians wide and high; it looks along `forward` at 0.5
vec3 pv_sector(vec3 forward, vec3 up, vec2 size, vec2 at) {
    vec3 x = cross(up, forward);
    x = dot(x, x) > 1e-10 ? normalize(x) : pv_perpendicular(forward);
    vec3 y = cross(forward, x);
    vec2 a = size * (at - 0.5);
    return normalize((forward * cos(a.x) + x * sin(a.x)) * cos(a.y) + y * sin(a.y));
}
