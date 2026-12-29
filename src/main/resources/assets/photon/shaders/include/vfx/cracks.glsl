#moj_import <photon:vfx/common.glsl>

// Apart from the other kinds of noise: whoever does not use it should not wait for it to compile.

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

float pv_crackOctaves(vec3 p, int octaves, float lacunarity, float roughness, out vec3 slope) {
    float sum = 0.0, weight = 1.0, all = 0.0, frequency = 1.0;
    slope = vec3(0.0);
    for (int n = 0; n < clamp(octaves, 1, 8); n++) {
        vec3 s;
        sum += pv_crackNoise(p * frequency + vec3(n) * vec3(17.13, 41.71, 29.37), s) * weight;
        slope += s * weight * frequency;
        all += weight;
        weight *= max(roughness, 0.0);
        frequency *= lacunarity;
    }
    slope /= all;
    return sum / all;
}
