#version 430
// Brings the pressure of every other cell in line with those around it, which are the turn of the next dispatch.
layout(local_size_x = 4, local_size_y = 4, local_size_z = 4) in;

layout(binding = 48) uniform sampler3D ps_divergence;
layout(binding = 0, r32f) uniform image3D ps_pressure;

const ivec3 SIDES[6] = ivec3[](ivec3(1, 0, 0), ivec3(-1, 0, 0), ivec3(0, 1, 0), ivec3(0, -1, 0), ivec3(0, 0, 1), ivec3(0, 0, -1));

void main() {
    ivec3 c = ivec3(gl_GlobalInvocationID);
    c.x = c.x * 2 + (c.y + c.z + PS_TURN & 1);
    if (any(greaterThanEqual(c, imageSize(ps_pressure)))) return;
    vec2 target = texelFetch(ps_divergence, c, 0).rg;
    int open = int(target.g + 0.5);
    if ((open & 63) == 0) return;
    float sum = 0.0;
    float count = 0.0;
    for (int i = 0; i < 6; i++) {
        if ((open >> i & 1) == 0) continue;
        sum += imageLoad(ps_pressure, c + SIDES[i]).r;
        count += 1.0;
    }
    float before = imageLoad(ps_pressure, c).r;
    imageStore(ps_pressure, c, vec4(mix(before, (sum - target.r) / count, PS_OVERSHOOT)));
}
