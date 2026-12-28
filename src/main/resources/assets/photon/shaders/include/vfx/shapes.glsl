#moj_import <photon:vfx/common.glsl>

// Shapes in their own frame, two functions each: how far a point is from the surface, negative inside, and a point of
// it for three numbers in 0..1. `thickness` is how much of the way to the middle counts, 0 the surface alone and 1 all
// of it, evenly by area or volume; `out` is the direction away from the shape there. Both take the shape's parameters
// in the order VFXShape lists them.

float pv_segment(vec3 p, vec3 a, vec3 b) {
    vec3 pa = p - a, ba = b - a;
    return length(pa - ba * clamp(dot(pa, ba) / max(dot(ba, ba), 1e-12), 0.0, 1.0));
}

// ---- sphere: radius, arc

float pv_sphereDistance(vec3 p, float radius, float arc) {
    return length(p) - radius;
}

vec3 pv_spherePoint(vec3 u, float thickness, float radius, float arc, out vec3 away) {
    away = pv_onSphere(u.x * arc / 360.0, u.y);
    float inner = 1.0 - thickness;
    return away * radius * pow(mix(inner * inner * inner, 1.0, u.z), 1.0 / 3.0);
}

// ---- box: size

float pv_boxDistance(vec3 p, vec3 size) {
    vec3 q = abs(p) - size * 0.5;
    return length(max(q, 0.0)) + min(max(q.x, max(q.y, q.z)), 0.0);
}

vec3 pv_boxPoint(vec3 u, float thickness, vec3 size, out vec3 away) {
    // each pair of sides is the base of a third of the volume, but not of the area
    vec3 share = thickness > 0.0 ? vec3(1.0 / 3.0) : size.yxx * size.zzy;
    share /= max(share.x + share.y + share.z, 1e-12);
    float pick = u.z;
    int axis = pick < share.x ? 0 : pick < share.x + share.y ? 1 : 2;
    float rest = clamp((axis == 0 ? pick : axis == 1 ? pick - share.x : pick - share.x - share.y) / max(share[axis], 1e-12), 0.0, 1.0) * 2.0;
    float side = rest < 1.0 ? -1.0 : 1.0;
    rest = rest < 1.0 ? rest : rest - 1.0;
    vec2 at = u.xy * 2.0 - 1.0;
    vec3 p = axis == 0 ? vec3(side, at) : axis == 1 ? vec3(at.x, side, at.y) : vec3(at, side);
    away = vec3(0.0);
    away[axis] = side;
    float inner = 1.0 - thickness;
    return p * size * 0.5 * pow(mix(inner * inner * inner, 1.0, rest), 1.0 / 3.0);
}

// ---- cone standing on its base: radius, top radius, height, arc

float pv_coneDistance(vec3 p, float radius, float top, float height, float arc) {
    float h = height * 0.5;
    vec2 q = vec2(length(p.xz), p.y - h);
    vec2 k1 = vec2(top, h);
    vec2 k2 = vec2(top - radius, height);
    vec2 a = vec2(q.x - min(q.x, q.y < 0.0 ? radius : top), abs(q.y) - h);
    vec2 b = q - k1 + k2 * clamp(dot(k1 - q, k2) / max(dot(k2, k2), 1e-12), 0.0, 1.0);
    return (b.x < 0.0 && a.y < 0.0 ? -1.0 : 1.0) * sqrt(min(dot(a, a), dot(b, b)));
}

vec3 pv_conePoint(vec3 u, float thickness, float radius, float top, float height, float arc, out vec3 away) {
    radius = max(radius, 0.0);
    top = max(top, 0.0);
    float t = radians(u.x * arc);
    float r, y;
    if (abs(top - radius) < 1e-5) {
        r = radius;
        y = u.y;
    } else if (thickness > 0.0) {
        r = pow(mix(radius * radius * radius, top * top * top, u.y), 1.0 / 3.0);
        y = (r - radius) / (top - radius);
    } else {
        r = sqrt(mix(radius * radius, top * top, u.y));
        y = (r - radius) / (top - radius);
    }
    float inner = 1.0 - thickness;
    away = pv_direction(vec3(cos(t) * height, radius - top, sin(t) * height));
    r *= sqrt(mix(inner * inner, 1.0, u.z));
    return vec3(cos(t) * r, y * height, sin(t) * r);
}

// ---- circle, lying flat: radius, arc

float pv_circleDistance(vec3 p, float radius, float arc) {
    return length(vec2(max(length(p.xz) - radius, 0.0), p.y));
}

vec3 pv_circlePoint(vec3 u, float thickness, float radius, float arc, out vec3 away) {
    float t = radians(u.x * arc);
    away = vec3(cos(t), 0.0, sin(t));
    float inner = 1.0 - thickness;
    return away * radius * sqrt(mix(inner * inner, 1.0, u.z));
}

// ---- torus, lying flat: radius, tube radius, arc

float pv_torusDistance(vec3 p, float radius, float tube, float arc) {
    return length(vec2(length(p.xz) - radius, p.y)) - tube;
}

vec3 pv_torusPoint(vec3 u, float thickness, float radius, float tube, float arc, out vec3 away) {
    float t = radians(u.x * arc);
    float goal = u.y * 6.28318531;
    // the outside of the ring is longer than the inside
    float inner = 1.0 - thickness;
    float reach = tube * sqrt(mix(inner * inner, 1.0, u.z));
    float lean = clamp(reach / max(radius, 1e-6), 0.0, 1.0);
    float f = goal;
    for (int i = 0; i < 4; i++) {
        f -= (f + lean * sin(f) - goal) / max(1.0 + lean * cos(f), 0.1);
    }
    vec3 ring = vec3(cos(t), 0.0, sin(t));
    away = ring * cos(f) + vec3(0.0, sin(f), 0.0);
    return ring * radius + away * reach;
}

// ---- line: from, to

float pv_lineDistance(vec3 p, vec3 from, vec3 to) {
    return pv_segment(p, from, to);
}

vec3 pv_linePoint(vec3 u, float thickness, vec3 from, vec3 to, out vec3 away) {
    away = pv_direction(to - from);
    return mix(from, to, u.x);
}

// ---- plane, facing up; endless but for where points are taken from: size

float pv_planeDistance(vec3 p, vec2 size) {
    return p.y;
}

vec3 pv_planePoint(vec3 u, float thickness, vec2 size, out vec3 away) {
    away = vec3(0.0, 1.0, 0.0);
    return vec3((u.x - 0.5) * size.x, 0.0, (u.y - 0.5) * size.y);
}
