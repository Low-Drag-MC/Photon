#version 150

// The volumetric haze over the finished frame, particles included: blended ONE, ONE_MINUS_SRC_COLOR, which is the
// soft add 1 - (1 - frame) * exp(-haze) without reading the frame back. Fog that hides what is behind it first
// darkens the frame by its transmittance, blended ONE, SRC_ALPHA.

#moj_import <photon:dynamic_light_depth.glsl>
#moj_import <photon:dynamic_light_bent.glsl>
#moj_import <photon:dynamic_light_layers.glsl>

// what a shader pack's picture has laid over its world
uniform sampler2D LayersSampler;
uniform sampler2D VolumeSampler;
uniform vec4 PackParams;      // x: over a shader pack's final image, z: there are layers
uniform ivec2 ViewportOrigin; // where the snapshot sits in the target being drawn (an editor scene's viewport)
uniform float LayersOver;
uniform int HazeMode;         // 0 the light the haze adds, 1 the transmittance of the fog

out vec4 fragColor;

void main() {
    float tint;
    ivec2 pixel = bent_from(ivec2(gl_FragCoord.xy) - ViewportOrigin, ScreenSize, tint);
    float depth = texelFetch(SceneDepthSampler, pixel, 0).r;
    // a pack's hand is drawn with its own projection, too close for any haze
    if (PackParams.x > 0.5 && depth < 0.56) discard;
    float z = depth >= 1.0 ? 1e6 : -viewPos((vec2(pixel) + 0.5) / ScreenSize, depth).z;
    vec4 volume = upsample(VolumeSampler, pixel, z, 1e6);
    if (HazeMode == 1) {
        // the layers are in front of the fog, and get back what the darkening takes from them
        vec3 layers = PackParams.z > 0.5 ? in_picture(texelFetch(LayersSampler, pixel, 0), LayersOver).rgb : vec3(0.0);
        fragColor = vec4(layers * tint * (1.0 - volume.a), volume.a);
    } else {
        fragColor = vec4(1.0 - exp(-volume.rgb), 1.0);
    }
}
