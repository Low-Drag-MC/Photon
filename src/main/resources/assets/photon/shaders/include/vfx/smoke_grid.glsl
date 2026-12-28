// For the kernels that move it on.

#moj_import <photon:vfx/smoke.glsl>

bool ps_isOuter(ivec3 c) {
    return any(lessThan(c, ivec3(1))) || any(greaterThan(c, ivec3(ps_size) - 2));
}

bool ps_isWithin(vec3 at) {
    return all(greaterThanEqual(at, vec3(0.5))) && all(lessThanEqual(at, ps_size - 0.5));
}

ivec3 ps_clamped(ivec3 c) {
    return clamp(c, ivec3(0), ivec3(ps_size) - 1);
}

vec3 ps_axis(int i) {
    return vec3(i == 0, i == 1, i == 2);
}
