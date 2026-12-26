#version 150

#moj_import <photon:pack_scene.glsl>

// Lays a finished layer over a pack's scene.
uniform sampler2D Scene;
uniform sampler2D Layer;
// the layer's alpha: 0 how much it covers, 1 how much is seen through it
uniform int SeenThrough;
// how much of the layer goes over the finished frame as well, less than all of it
uniform float Over;

out vec4 fragColor;

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    ivec2 size = textureSize(Scene, 0);
    vec4 layer = textureSize(Layer, 0) == size ? texelFetch(Layer, pixel, 0)
            : texture(Layer, gl_FragCoord.xy / vec2(size));
    float kept = clamp(SeenThrough == 1 ? layer.a : 1.0 - layer.a, 0.0, 1.0);
    // untouched pixels keep their bits, whatever the table is worth
    if (kept == 1.0 && layer.rgb == vec3(0.0) || any(isnan(layer))) discard;

    // so much of it that with the rest over it, it shows as often as once: see CutLayer.inside
    float inside = (1.0 - Over) / (1.0 - Over * (1.0 - kept));
    layer.rgb *= inside;
    kept = 1.0 - (1.0 - kept) * inside;

    fragColor = vec4(laid_over(texelFetch(Scene, pixel, 0).rgb, layer.rgb, kept), 1.0);
}
