#version 430
// What the particles ask for, from whole numbers they could add up to volumes that can be looked up in between.
layout(local_size_x = 4, local_size_y = 4, local_size_z = 4) in;
#moj_import <photon:vfx/smoke_grid.glsl>

layout(std430, binding = 5) readonly buffer PS_Splats { uint pv_drawArguments[2]; uint ps_large; uint ps_fed; int ps_splats[]; };
layout(binding = 0, rgba16f) writeonly uniform image3D ps_addedSmoke;
layout(binding = 1, rgba16f) writeonly uniform image3D ps_pull;
layout(binding = 2, rg16f) writeonly uniform image3D ps_addedHeat;

void main() {
    ivec3 c = ivec3(gl_GlobalInvocationID);
    ivec3 size = ivec3(ps_size) / 2;
    if (any(greaterThanEqual(c, size))) return;
    int at = ((c.z * size.y + c.y) * size.x + c.x) * PS_SPLAT_WORDS;
    float given[PS_SPLAT_WORDS];
    for (int i = 0; i < PS_SPLAT_WORDS; i++) given[i] = float(ps_splats[at + i]) / ps_unit(i);
    int from = size.x * size.y * size.z * PS_SPLAT_WORDS;
    for (uint n = 0u; n < min(ps_large, PS_MOST_LARGE); n++, from += PS_LARGE_WORDS) {
        vec3 middle = vec3(intBitsToFloat(ps_splats[from]), intBitsToFloat(ps_splats[from + 1]), intBitsToFloat(ps_splats[from + 2]));
        vec3 line = vec3(intBitsToFloat(ps_splats[from + 4]), intBitsToFloat(ps_splats[from + 5]), intBitsToFloat(ps_splats[from + 6]));
        vec3 off = ps_offLine(vec3(c) + 0.5 - middle, line) / intBitsToFloat(ps_splats[from + 3]);
        float much = max(1.0 - dot(off, off), 0.0);
        if (much <= 0.0) continue;
        for (int i = 0; i < PS_SPLAT_WORDS; i++) given[i] += intBitsToFloat(ps_splats[from + 7 + i]) * much * much;
    }
    vec4 smoke = vec4(given[1], given[2], given[3], given[0]);
    vec4 pull = vec4(given[6], given[7], given[8], given[5]);
    imageStore(ps_addedSmoke, c, smoke);
    imageStore(ps_pull, c, pull);
    // and how fast all there is goes away
    imageStore(ps_addedHeat, c, vec4(given[4], given[9], 0.0, 0.0));
}
