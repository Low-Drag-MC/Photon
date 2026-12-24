// Bends a picture by what KilaMaterial's stacked screen distortions added up (StackedDistortion).

uniform sampler2D DiffuseSampler;
// rg = the summed push in screen uv, b = how far their tints darken (negative brightens), a = the nearest distortion's eye depth
uniform sampler2D OffsetSampler;
uniform sampler2D DepthSampler;
// rg = the summed push times each distortion's colour fringe: red goes that much further, blue that much less far
uniform sampler2D FringeSampler;
uniform mat4 U_InverseProjectionMatrix;
// x = 1 while the scene depth is bound, y = 1 while the fringe is
uniform vec4 KilaStackParams;

float eye_from_ndcz(float ndcZ) {
    vec4 view = U_InverseProjectionMatrix * vec4(0.0, 0.0, ndcZ, 1.0);
    return -(view.z / view.w);
}

// from the pixel, not a varying: the picture is framebuffer-sized, whatever viewport the editor's scene left set
vec2 picture_uv() {
    return gl_FragCoord.xy / vec2(textureSize(DiffuseSampler, 0));
}

// a pack's picture may be smaller than the screen the offsets were drawn for
ivec2 offset_texel() {
    return ivec2(picture_uv() * vec2(textureSize(OffsetSampler, 0)));
}

// Whether any distortion does something to this pixel.
bool is_bent() {
    ivec2 texel = offset_texel();
    return texelFetch(OffsetSampler, texel, 0).rgb != vec3(0.0)
            || KilaStackParams.y > 0.5 && texelFetch(FringeSampler, texel, 0).rg != vec2(0.0);
}

// What shows at this pixel of the picture; `light` is what the tints leave of it.
vec3 bent_picture(out float light) {
    vec2 here = picture_uv();
    ivec2 texel = offset_texel();
    vec4 offset = texelFetch(OffsetSampler, texel, 0);
    light = max(1.0 - offset.b, 0.0);
    vec2 push = offset.rg;
    float kept = 1.0;
    if (KilaStackParams.x > 0.5 && offset.a < 60000.0) {
        float there = eye_from_ndcz(texture(DepthSampler, here + push).r * 2.0 - 1.0);
        kept = clamp((there - offset.a) / 0.25, 0.0, 1.0);
        push *= kept;
    }
    if (KilaStackParams.y > 0.5) {
        vec2 fringe = texelFetch(FringeSampler, texel, 0).rg * kept;
        return vec3(texture(DiffuseSampler, here + push + fringe).r, texture(DiffuseSampler, here + push).g,
                texture(DiffuseSampler, here + push - fringe).b);
    }
    return texture(DiffuseSampler, here + push).rgb;
}
