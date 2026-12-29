#moj_import <photon:vfx/common.glsl>

// Gradient noise in three dimensions with its derivative, in about -1..1.
float pv_noise(vec3 p, out vec3 slope) {
    vec3 i = floor(p);
    vec3 f = p - i;
    vec3 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    vec3 du = 30.0 * f * f * (f * (f - 2.0) + 1.0);
    uvec3 c = uvec3(ivec3(i));
    vec3 g[8];
    float v[8];
    for (int n = 0; n < 8; n++) {
        uvec3 o = uvec3(n & 1, (n >> 1) & 1, n >> 2);
        uvec3 h = pv_hash3(c + o);
        g[n] = pv_onSphere(pv_unit(h.x), pv_unit(h.y));
        v[n] = dot(g[n], f - vec3(o));
    }
    vec3 gx0 = mix(g[0], g[1], u.x), gx1 = mix(g[2], g[3], u.x), gx2 = mix(g[4], g[5], u.x), gx3 = mix(g[6], g[7], u.x);
    float x0 = mix(v[0], v[1], u.x), x1 = mix(v[2], v[3], u.x), x2 = mix(v[4], v[5], u.x), x3 = mix(v[6], v[7], u.x);
    float y0 = mix(x0, x1, u.y), y1 = mix(x2, x3, u.y);
    slope = mix(mix(gx0, gx1, u.y), mix(gx2, gx3, u.y), u.z);
    slope.x += du.x * mix(mix(v[1] - v[0], v[3] - v[2], u.y), mix(v[5] - v[4], v[7] - v[6], u.y), u.z);
    slope.y += du.y * mix(x1 - x0, x3 - x2, u.z);
    slope.z += du.z * (y1 - y0);
    slope *= 1.6;
    return mix(y0, y1, u.z) * 1.6;
}

// Value noise, 0..1.
float pv_valueNoise(vec3 p, out vec3 slope) {
    vec3 i = floor(p);
    vec3 f = p - i;
    vec3 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    vec3 du = 30.0 * f * f * (f * (f - 2.0) + 1.0);
    uvec3 c = uvec3(ivec3(i));
    float v[8];
    for (int n = 0; n < 8; n++) {
        v[n] = pv_unit(pv_hash3(c + uvec3(n & 1, (n >> 1) & 1, n >> 2)).x);
    }
    float x0 = mix(v[0], v[1], u.x), x1 = mix(v[2], v[3], u.x), x2 = mix(v[4], v[5], u.x), x3 = mix(v[6], v[7], u.x);
    float y0 = mix(x0, x1, u.y), y1 = mix(x2, x3, u.y);
    slope = du * vec3(mix(mix(v[1] - v[0], v[3] - v[2], u.y), mix(v[5] - v[4], v[7] - v[6], u.y), u.z),
            mix(x1 - x0, x3 - x2, u.z), y1 - y0);
    return mix(y0, y1, u.z);
}

// The distance to the nearest of one point in each cell, 0 to about 1; the slope points away from it.
float pv_cellNoise(vec3 p, out vec3 slope) {
    vec3 i = floor(p);
    vec3 f = p - i;
    ivec3 c = ivec3(i);
    float best = 8.0;
    slope = vec3(0.0);
    for (int n = 0; n < 27; n++) {
        ivec3 o = ivec3(n % 3, (n / 3) % 3, n / 9) - 1;
        uvec3 h = pv_hash3(uvec3(c + o));
        vec3 d = f - vec3(o) - vec3(pv_unit(h.x), pv_unit(h.y), pv_unit(h.z));
        float l = dot(d, d);
        if (l < best) {
            best = l;
            slope = d;
        }
    }
    float l = sqrt(best);
    slope /= max(l, 1e-6);
    return l;
}

// How far it is to the border between two of those cells: 0 on it, up to about 0.7 inside.
float pv_crackNoise(vec3 p, out vec3 slope) {
    vec3 i = floor(p);
    vec3 f = p - i;
    ivec3 c = ivec3(i);
    vec3 there[27];
    vec3 own = vec3(8.0);
    for (int n = 0; n < 27; n++) {
        ivec3 o = ivec3(n % 3, (n / 3) % 3, n / 9) - 1;
        uvec3 h = pv_hash3(uvec3(c + o));
        there[n] = vec3(o) + vec3(pv_unit(h.x), pv_unit(h.y), pv_unit(h.z)) - f;
        if (dot(there[n], there[n]) < dot(own, own)) own = there[n];
    }
    float near = 8.0;
    slope = vec3(0.0);
    for (int n = 0; n < 27; n++) {
        vec3 across = there[n] - own;
        float wide = length(across);
        if (wide < 1e-5) continue;
        float d = dot(0.5 * (own + there[n]), across / wide);
        if (d < near) {
            near = d;
            slope = -across / wide;
        }
    }
    return near;
}

// Octaves of one of them: 0 gradient, 1 value, 2 cells, 3 cracks. The sum keeps the range of one.
float pv_octaves(int kind, vec3 p, int octaves, float lacunarity, float roughness, out vec3 slope) {
    float sum = 0.0, weight = 1.0, all = 0.0, frequency = 1.0;
    slope = vec3(0.0);
    roughness = max(roughness, 0.0);
    for (int n = 0; n < clamp(octaves, 1, 8); n++) {
        vec3 s;
        vec3 at = p * frequency + vec3(n) * vec3(17.13, 41.71, 29.37);
        float v = kind == 0 ? pv_noise(at, s) : kind == 1 ? pv_valueNoise(at, s) : kind == 2 ? pv_cellNoise(at, s) : pv_crackNoise(at, s);
        sum += v * weight;
        slope += s * weight * frequency;
        all += weight;
        weight *= roughness;
        frequency *= lacunarity;
    }
    slope /= all;
    return sum / all;
}

// Swirls without sources or sinks: the cross product of two gradients has no divergence.
vec3 pv_curlNoise(vec3 p, int octaves, float lacunarity, float roughness, float time) {
    vec3 a, b;
    pv_octaves(0, p + time * vec3(0.31, 0.17, -0.23), octaves, lacunarity, roughness, a);
    pv_octaves(0, p + vec3(63.7, -11.3, 37.1) - time * vec3(0.21, -0.29, 0.13), octaves, lacunarity, roughness, b);
    return cross(a, b);
}

// Along a line, 0..1, for each key another.
float pv_flicker(float t, uint key) {
    float i = floor(t);
    float f = t - i;
    uint n = uint(int(i));
    return mix(pv_unit(pv_hash(pv_hash(n) ^ key)), pv_unit(pv_hash(pv_hash(n + 1u) ^ key)), f * f * (3.0 - 2.0 * f));
}
