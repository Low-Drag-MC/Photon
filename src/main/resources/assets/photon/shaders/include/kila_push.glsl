// How KilaMaterial's stacked screen distortions push a picture, from what StackedDistortion added up.

// rg = the summed push in screen uv, b = how far their tints darken (negative brightens), a = the nearest distortion's eye depth
uniform sampler2D OffsetSampler;
uniform sampler2D DepthSampler;
uniform mat4 U_InverseProjectionMatrix;
// x = 1 while the scene depth is bound, y = 1 while the fringe is, z = 1 where the picture is bent already
uniform vec4 KilaStackParams;

float eye_from_ndcz(float ndcZ) {
    vec4 view = U_InverseProjectionMatrix * vec4(0.0, 0.0, ndcZ, 1.0);
    return -(view.z / view.w);
}

// From `here`, in uv, to what shows there. `kept` is what is left of the push before something nearer than the distortion.
vec2 push_at(vec2 here, vec4 offset, out float kept) {
    kept = 1.0;
    if (KilaStackParams.x > 0.5 && offset.a < 60000.0) {
        float there = eye_from_ndcz(texture(DepthSampler, here + offset.rg).r * 2.0 - 1.0);
        kept = clamp((there - offset.a) / 0.25, 0.0, 1.0);
    }
    return offset.rg * kept;
}
