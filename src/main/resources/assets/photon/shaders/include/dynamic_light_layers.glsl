// A shader pack's layers on their way into its picture: `over` of them is only laid over the finished frame, after the light.
// What there is in the picture until then, of `layers` that let `a` of the world through. See CutLayer.inside.
vec4 in_picture(vec4 layers, float over) {
    float inside = (1.0 - over) / (1.0 - over * (1.0 - layers.a));
    return vec4(layers.rgb * inside, 1.0 - (1.0 - layers.a) * inside);
}
