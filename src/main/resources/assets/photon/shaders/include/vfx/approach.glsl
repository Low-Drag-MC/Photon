// how far a value gets in one step: "by" is the speed times the time, first upwards, then downwards

float pv_approachSmoothly(float x, float to, vec2 by) {
    return mix(to, x, exp(to < x ? -by.y : -by.x));
}

float pv_approachSteadily(float x, float to, vec2 by) {
    return to < x ? max(x - by.y, to) : min(x + by.x, to);
}

// several numbers go down when they get shorter as a whole

vec2 pv_approachSmoothly(vec2 x, vec2 to, vec2 by) {
    return mix(to, x, exp(dot(to, to) < dot(x, x) ? -by.y : -by.x));
}

vec2 pv_approachSteadily(vec2 x, vec2 to, vec2 by) {
    return x + (to - x) * min((dot(to, to) < dot(x, x) ? by.y : by.x) / max(distance(x, to), 1e-9), 1.0);
}

vec3 pv_approachSmoothly(vec3 x, vec3 to, vec2 by) {
    return mix(to, x, exp(dot(to, to) < dot(x, x) ? -by.y : -by.x));
}

vec3 pv_approachSteadily(vec3 x, vec3 to, vec2 by) {
    return x + (to - x) * min((dot(to, to) < dot(x, x) ? by.y : by.x) / max(distance(x, to), 1e-9), 1.0);
}

vec4 pv_approachSmoothly(vec4 x, vec4 to, vec2 by) {
    return mix(to, x, exp(dot(to, to) < dot(x, x) ? -by.y : -by.x));
}

vec4 pv_approachSteadily(vec4 x, vec4 to, vec2 by) {
    return x + (to - x) * min((dot(to, to) < dot(x, x) ? by.y : by.x) / max(distance(x, to), 1e-9), 1.0);
}

vec4 pv_turnTowards(vec4 q, vec4 to, float share, float angle) {
    if (dot(q, to) < 0.0) to = -to;
    return angle < 1e-3 ? to : (sin((1.0 - share) * angle) * q + sin(share * angle) * to) / sin(angle);
}

float pv_halfTurn(vec4 q, vec4 to) {
    return acos(clamp(abs(dot(q, to)), 0.0, 1.0));
}

vec4 pv_approachTurnSmoothly(vec4 q, vec4 to, vec2 by) {
    return normalize(pv_turnTowards(q, to, 1.0 - exp(-by.x), pv_halfTurn(q, to)));
}

// in degrees
vec4 pv_approachTurnSteadily(vec4 q, vec4 to, vec2 by) {
    float angle = pv_halfTurn(q, to);
    return normalize(pv_turnTowards(q, to, min(by.x / max(degrees(2.0 * angle), 1e-6), 1.0), angle));
}
