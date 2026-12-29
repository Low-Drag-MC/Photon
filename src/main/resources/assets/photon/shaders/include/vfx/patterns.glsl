#moj_import <photon:vfx/shapes.glsl>

// Figures of lines that lie flat, for shapes.glsl: a point for u.x runs along all of the line there is, so that particles
// in a row or evenly spread are so on the figure, too. They have no inside for `thickness` to fill.

// how far a point is from a flat figure whose nearest line is that far away in the plane
float pv_flatly(float plane, vec3 p) {
    return length(vec2(plane, p.y));
}

// ---- rings, one in another: radius, rings

float pv_ringsDistance(vec3 p, float radius, int rings) {
    float each = max(radius, 1e-5) / float(max(rings, 1)), r = length(p.xz);
    return pv_flatly(abs(r - clamp(round(r / each), 1.0, float(max(rings, 1))) * each), p);
}

vec3 pv_ringsPoint(vec3 u, float thickness, float radius, int rings, out vec3 away) {
    rings = max(rings, 1);
    // each ring has as much of the line as it is long
    float place = u.x * float(rings * (rings + 1) / 2);
    float ring = clamp(ceil((sqrt(1.0 + 8.0 * place) - 1.0) * 0.5), 1.0, float(rings));
    float t = 6.28318531 * (place - ring * (ring - 1.0) * 0.5) / ring;
    away = vec3(cos(t), 0.0, sin(t));
    return away * radius * ring / float(rings);
}

// ---- rows side by side, along x: size, rows

float pv_rowsDistance(vec3 p, vec2 size, int rows) {
    float n = float(max(rows, 1) - 1), each = n > 0.0 ? size.y / n : 1.0;
    float row = n > 0.0 ? clamp(round((p.z + 0.5 * size.y) / each), 0.0, n) : 0.0;
    float z = n > 0.0 ? row * each - 0.5 * size.y : 0.0;
    return length(vec3(max(abs(p.x) - 0.5 * size.x, 0.0), p.y, p.z - z));
}

vec3 pv_rowsPoint(vec3 u, float thickness, vec2 size, int rows, out vec3 away) {
    float n = float(max(rows, 1)), row = min(floor(u.x * n), n - 1.0);
    away = vec3(0.0, 1.0, 0.0);
    return vec3((u.x * n - row - 0.5) * size.x, 0.0, n > 1.0 ? (row / (n - 1.0) - 0.5) * size.y : 0.0);
}

// ---- star of straight lines between points on a circle, every one with the one so many further: radius, points, skip

float pv_starDistance(vec3 p, float radius, int points, int skip) {
    int n = clamp(points, 2, 64);
    float turn = 6.28318531 / float(n), half_ = 0.5 * turn * float(skip);
    float near = 1e9;
    for (int i = 0; i < n; i++) {
        float t = turn * float(i) + half_;
        vec2 across = vec2(cos(t), sin(t));
        vec2 at = vec2(dot(p.xz, across) - radius * cos(half_), max(abs(dot(p.xz, vec2(-across.y, across.x))) - abs(radius * sin(half_)), 0.0));
        near = min(near, dot(at, at));
    }
    return pv_flatly(sqrt(near), p);
}

vec3 pv_starPoint(vec3 u, float thickness, float radius, int points, int skip, out vec3 away) {
    int n = clamp(points, 2, 64);
    float turn = 6.28318531 / float(n), side = min(floor(u.x * float(n)), float(n - 1)), half_ = 0.5 * turn * float(skip);
    float t = turn * side + half_, along = (u.x * float(n) - side) * 2.0 - 1.0;
    away = vec3(cos(t), 0.0, sin(t));
    return radius * (away * cos(half_) + vec3(-away.z, 0.0, away.x) * sin(half_) * along);
}

// ---- arms that wind out from the middle: radius, arms, turns

float pv_armsDistance(vec3 p, float radius, int arms, float turns) {
    radius = max(radius, 1e-5);
    float r = length(p.xz), n = float(max(arms, 1)), winds = 6.28318531 * turns / radius;
    float off = (r > 1e-6 ? atan(p.z, p.x) : 0.0) / 6.28318531 * n - winds * min(r, radius) / 6.28318531 * n;
    float near = 1e9;
    // the arms on both sides on the circle through here, and from there along each to where it is nearest
    for (int side = 0; side < 2; side++) {
        float turn = (floor(off) + float(side)) / n * 6.28318531, at = min(r, radius);
        for (int i = 0; i < 4; i++) {
            float t = winds * at + turn;
            vec2 way = vec2(cos(t), sin(t)), along = way + winds * at * vec2(-way.y, way.x);
            at = clamp(at + dot(p.xz - way * at, along) / dot(along, along), 0.0, radius);
        }
        near = min(near, distance(p.xz, at * vec2(cos(winds * at + turn), sin(winds * at + turn))));
    }
    return pv_flatly(near, p);
}

vec3 pv_armsPoint(vec3 u, float thickness, float radius, int arms, float turns, out vec3 away) {
    float n = float(max(arms, 1)), arm = min(floor(u.x * n), n - 1.0), goal = u.x * n - arm;
    // the way along an arm grows faster than the way out
    float a = 6.28318531 * abs(turns), t = goal;
    if (a > 1e-2) {
        float whole = sqrt(1.0 + a * a) + asinh(a) / a;
        t = sqrt(goal);
        for (int i = 0; i < 4; i++) t = clamp(t - (t * sqrt(1.0 + a * a * t * t) + asinh(a * t) / a - goal * whole) / (2.0 * sqrt(1.0 + a * a * t * t)), 0.0, 1.0);
    }
    float turn = 6.28318531 * (turns * t + arm / n);
    away = vec3(cos(turn), 0.0, sin(turn));
    return away * radius * t;
}

// ---- honeycomb: radius of the patch, width of a cell

vec2 pv_combCenter(vec2 p) {
    vec2 s = vec2(1.0, 1.7320508), a = (floor(p / s) + 0.5) * s, b = round(p / s) * s;
    return dot(p - a, p - a) < dot(p - b, p - b) ? a : b;
}

float pv_combReach(vec2 q) {
    q = abs(q);
    return max(q.x, 0.5 * q.x + 0.8660254 * q.y);
}

float pv_combDistance(vec3 p, float radius, float cell) {
    cell = max(cell, 1e-4);
    vec2 at = p.xz / cell;
    return length(vec3((0.5 - pv_combReach(at - pv_combCenter(at))) * cell, p.y, max(length(p.xz) - radius, 0.0)));
}

vec3 pv_combPoint(vec3 u, float thickness, float radius, float cell, out vec3 away) {
    cell = max(cell, 1e-4);
    float t = 6.28318531 * u.x;
    vec2 at = vec2(cos(t), sin(t)) * sqrt(u.z) * radius / cell, middle = pv_combCenter(at), off = at - middle;
    // from the middle of its cell out to the wall
    off = dot(off, off) > 1e-10 ? off * 0.5 / pv_combReach(off) : vec2(0.5, 0.0);
    away = pv_direction(vec3(off.x, 0.0, off.y));
    return vec3(middle.x + off.x, 0.0, middle.y + off.y) * cell;
}

// ---- figures that are where a field is zero: x how far it is from that, yz how it rises, w how much it bends

float pv_toZero(vec4 field) {
    float steep = length(field.yz);
    return 2.0 * abs(field.x) / max(steep + sqrt(steep * steep + 2.0 * field.w * abs(field.x)), 1e-6);
}

// zero wherever the value is a whole number of half turns
vec4 pv_stripes(float value, vec2 rise, float bend) {
    return vec4(value - 3.14159265 * round(value / 3.14159265), rise, bend);
}

vec3 pv_riseOf(vec4 field, vec3 p, float plane) {
    vec2 way = field.yz * (field.x < 0.0 ? -1.0 : 1.0) / max(length(field.yz), 1e-6) * plane;
    return pv_direction(vec3(way.x, p.y, way.y));
}

vec2 pv_zeroStep(vec2 at, vec4 field, float most) {
    vec2 way = -field.x * field.yz / max(dot(field.yz, field.yz), 1e-3);
    return at + way * min(1.0, most / max(length(way), 1e-6));
}

// where to begin instead when no zero is found from here
vec2 pv_elsewhere(vec2 u) {
    return fract(u + vec2(0.7548777, 0.5698403));
}

// sand on a plate that sounds: size, waves across, waves the other way, lines between them

vec4 pv_sandField(vec2 p, float size, float across, float other, float lines) {
    float k = 3.14159265 / max(size, 1e-4), most = k * max(abs(across), abs(other));
    vec2 a = (p + 0.5 * size) * k * across, b = (p + 0.5 * size) * k * other;
    float f = cos(a.x) * cos(b.y) - cos(b.x) * cos(a.y);
    vec2 g = k * vec2(-across * sin(a.x) * cos(b.y) + other * sin(b.x) * cos(a.y), -other * cos(a.x) * sin(b.y) + across * cos(b.x) * sin(a.y));
    return lines > 0.0 ? pv_stripes(lines * f, lines * g, lines * most * most) : vec4(f, g, most * most);
}

float pv_sandDistance(vec3 p, float size, float across, float other, float lines) {
    vec2 over = max(abs(p.xz) - 0.5 * size, 0.0);
    return length(vec3(pv_toZero(pv_sandField(p.xz, size, across, other, lines)), p.y, length(over)));
}

vec3 pv_sandSlope(vec3 p, float size, float across, float other, float lines) {
    vec4 field = pv_sandField(p.xz, size, across, other, lines);
    return pv_riseOf(field, p, pv_toZero(field));
}

vec3 pv_sandPoint(vec3 u, float thickness, float size, float across, float other, float lines, out vec3 away) {
    vec2 at = vec2(0.0);
    vec4 field = vec4(0.0);
    for (int tries = 0; tries < 4; tries++, u.xy = pv_elsewhere(u.xy)) {
        at = (u.xy - 0.5) * size;
        for (int i = 0; i < 6; i++) at = clamp(pv_zeroStep(at, pv_sandField(at, size, across, other, lines), 0.1 * size), -0.5 * size, 0.5 * size);
        field = pv_sandField(at, size, across, other, lines);
        if (pv_toZero(field) < 1e-3 * size) break;
    }
    away = pv_riseOf(field, vec3(0.0), 1.0);
    return vec3(at.x, 0.0, at.y);
}

// waves from several sides, never twice the same but for 2, 3, 4 and 6 of them: radius, sides, wave length, lines

vec4 pv_weaveField(vec2 p, int sides, float wave, float lines) {
    float k = 6.28318531 / max(wave, 1e-4), f = 0.0;
    vec2 g = vec2(0.0);
    int n = clamp(sides, 2, 16);
    for (int i = 0; i < n; i++) {
        float t = 6.28318531 * float(i) / float(n);
        vec2 way = vec2(cos(t), sin(t));
        f += cos(dot(p, way) * k);
        g -= sin(dot(p, way) * k) * k * way;
    }
    return pv_stripes(lines * f + 0.6, lines * g, abs(lines) * k * k * 0.5 * float(n));
}

float pv_weaveDistance(vec3 p, float radius, int sides, float wave, float lines) {
    return length(vec3(pv_toZero(pv_weaveField(p.xz, sides, wave, lines)), p.y, max(length(p.xz) - radius, 0.0)));
}

vec3 pv_weaveSlope(vec3 p, float radius, int sides, float wave, float lines) {
    vec4 field = pv_weaveField(p.xz, sides, wave, lines);
    return pv_riseOf(field, p, pv_toZero(field));
}

vec3 pv_weavePoint(vec3 u, float thickness, float radius, int sides, float wave, float lines, out vec3 away) {
    vec2 at = vec2(0.0);
    vec4 field = vec4(0.0);
    for (int tries = 0; tries < 4; tries++, u.xz = pv_elsewhere(u.xz)) {
        float t = 6.28318531 * u.x;
        at = vec2(cos(t), sin(t)) * sqrt(u.z) * radius;
        for (int i = 0; i < 6; i++) at = pv_zeroStep(at, pv_weaveField(at, sides, wave, lines), 0.15 * wave);
        field = pv_weaveField(at, sides, wave, lines);
        if (pv_toZero(field) < 1e-3 * wave && length(at) <= radius) break;
    }
    away = pv_riseOf(field, vec3(0.0), 1.0);
    return vec3(at.x, 0.0, at.y);
}
