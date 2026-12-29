// What a dynamic light does with distance and direction, for whoever has the lights: see dynamic_light.glsl.

// windowed inverse square, zero at the range
float photon_attenuation(float distanceSq, float range) {
    float range2 = range * range;
    if (distanceSq >= range2) return 0.0;
    float window = clamp(1.0 - (distanceSq * distanceSq) / (range2 * range2), 0.0, 1.0);
    return window * window / (distanceSq + 1.0);
}

float photon_spot(vec3 toLightDir, vec4 t1, vec4 t2, vec4 t3) {
    return t1.w > 0.5 ? smoothstep(t2.w, t3.x, dot(-toLightDir, t2.xyz)) : 1.0;
}

// Henyey-Greenstein, normalised to a mean of 1
float photon_phase(float cosTheta, float g) {
    float k = 1.0 + g * g - 2.0 * g * cosTheta;
    return (1.0 - g * g) / (k * sqrt(k));
}

// a direction of any length to [0, 1]^2, octahedral
vec2 photon_octEncode(vec3 v) {
    vec3 n = v / max(abs(v.x) + abs(v.y) + abs(v.z), 1e-20);
    vec2 p = n.z >= 0.0 ? n.xy : (1.0 - abs(n.yx)) * vec2(n.x >= 0.0 ? 1.0 : -1.0, n.y >= 0.0 ? 1.0 : -1.0);
    return p * 0.5 + 0.5;
}
