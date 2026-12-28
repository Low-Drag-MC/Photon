#version 430
// Lets the pressure push, after which as much comes into every cell as leaves it.
layout(local_size_x = 4, local_size_y = 4, local_size_z = 4) in;

layout(binding = 48) uniform sampler3D ps_pressure;
layout(binding = 49) uniform sampler3D ps_solid;
layout(binding = 0, rgba16f) uniform image3D ps_flow;

void main() {
    ivec3 c = ivec3(gl_GlobalInvocationID);
    if (texelFetch(ps_solid, c, 0).r > 0.0) return;
    vec4 flow = imageLoad(ps_flow, c);
    float here = texelFetch(ps_pressure, c, 0).r;
    for (int i = 0; i < 3; i++) {
        ivec3 e = ivec3(i == 0, i == 1, i == 2);
        if (c[i] > 0 && texelFetch(ps_solid, c - e, 0).r == 0.0) flow[i] -= here - texelFetch(ps_pressure, c - e, 0).r;
    }
    imageStore(ps_flow, c, flow);
}
