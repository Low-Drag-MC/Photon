#version 430
// How much light gets through the smoke to each place: from the sun, and from straight above for that of the sky.
layout(local_size_x = 4, local_size_y = 4, local_size_z = 4) in;
#moj_import <photon:vfx/smoke_grid.glsl>

layout(binding = 48) uniform sampler3D ps_smoke;
layout(binding = 0, rg16f) writeonly uniform image3D ps_light;

float through(vec3 at, vec3 way, float stride, float growth, int steps) {
    float smoke = 0.0;
    for (int i = 0; i < steps; i++) {
        at += way * (0.5 * stride);
        if (any(lessThan(at, vec3(0.0))) || any(greaterThan(at, ps_size))) break;
        smoke += texture(ps_smoke, at / ps_size).a * stride;
        at += way * (0.5 * stride);
        stride *= growth;
    }
    float depth = smoke * ps_thickness * ps_cell;
    // what is scattered on the way still gets there
    return max(exp(-depth), 0.55 * exp(-0.25 * depth));
}

void main() {
    vec3 at = (vec3(gl_GlobalInvocationID) + 0.5) * 2.0;
    imageStore(ps_light, ivec3(gl_GlobalInvocationID), vec4(through(at, ps_sun, 1.5, 1.12, 20), through(at, ps_up, 2.0, 1.4, 9), 0.0, 0.0));
}
