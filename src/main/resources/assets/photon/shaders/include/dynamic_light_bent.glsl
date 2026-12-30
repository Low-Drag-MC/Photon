// Under a shader pack whose picture the stacked distortions have bent: the light, which comes after, goes where they moved
// what it falls on.

#moj_import <photon:kila_push.glsl>

// The pixel of the world that shows at `pixel`; `light` is what the tints leave of it.
ivec2 bent_from(ivec2 pixel, vec2 size, out float light) {
    light = 1.0;
    if (KilaStackParams.z < 0.5) return pixel;
    vec2 here = (vec2(pixel) + 0.5) / size;
    vec4 offset = texelFetch(OffsetSampler, ivec2(here * vec2(textureSize(OffsetSampler, 0))), 0);
    float kept;
    vec2 there = here + push_at(here, offset, kept);
    // as good as black, but not divided by
    light = max(1.0 - offset.b, 0.02);
    return clamp(ivec2(there * size), ivec2(0), ivec2(size) - 1);
}
