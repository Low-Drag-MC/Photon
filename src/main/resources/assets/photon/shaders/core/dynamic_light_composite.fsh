#version 150

// Full resolution: upsample the light buffer (depth-aware), estimate the albedo from the frame
// already lit by vanilla (or a shader pack), and add albedo * light. The haze goes on later, over the particles.

#moj_import <photon:dynamic_light_depth.glsl>
#moj_import <photon:dynamic_light_bent.glsl>
#moj_import <photon:dynamic_light_layers.glsl>

uniform sampler2D SceneColorSampler;
// what a shader pack's picture has laid over its world, and in a how much of the world is seen through that
uniform sampler2D LayersSampler;
// those of the layers beneath the effects: where they cover nothing of the world, what the surfaces there glow by themselves
uniform sampler2D OwnLightSampler;
// the shader pack's picture without the effects
uniform sampler2D PackPictureSampler;
uniform sampler2D IrradianceSampler;

uniform mat4 IViewMat;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;
uniform int FogShape;
uniform vec3 LightmapFloor;
uniform vec4 FaceShade;     // down, up, north/south, east/west
uniform float AlbedoMax;
uniform vec4 PackParams;    // x: over a shader pack's final image, y: assumed darkest pack lighting, z: 1 there are layers,
                            // 2 and the picture without the effects, w: one beneath the effects
uniform float LayersOver;
uniform int DebugMode;
uniform ivec2 ViewportOrigin;  // where the snapshot sits in the target being drawn (an editor scene's viewport)

out vec4 fragColor;

float fogValue(vec3 relative) {
    float dist = FogShape == 0 ? length(relative) : max(length(relative.xz), abs(relative.y));
    if (dist <= FogStart) return 0.0;
    return (dist < FogEnd ? smoothstep(FogStart, FogEnd, dist) : 1.0) * FogColor.a;
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy) - ViewportOrigin;
    // a shader pack's picture may be smaller than the screen
    vec3 scene = texture(SceneColorSampler, (vec2(pixel) + 0.5) / ScreenSize).rgb;
    float tint;
    pixel = bent_from(pixel, ScreenSize, tint);
    float depth = texelFetch(SceneDepthSampler, pixel, 0).r;
    bool afterPack = PackParams.x > 0.5;
    // the hand under a pack is drawn with its own projection; the volume view shows the haze pass alone
    if (depth >= 1.0 || (afterPack && depth < 0.56) || DebugMode == 6) {
        fragColor = vec4(DebugMode == 0 ? scene : vec3(0.0), 1.0);
        return;
    }
    scene /= tint;

    vec3 p = viewPos((vec2(pixel) + 0.5) / ScreenSize, depth);
    vec4 light = upsample(IrradianceSampler, pixel, -p.z, 1e9);

    mat3 viewToWorld = mat3(IViewMat);
    vec3 nw = normalize(viewToWorld * reconstructNormal(pixel, p));
    vec3 an = abs(nw);
    float major = max(an.x, max(an.y, an.z));
    // undo vanilla's per-face shading, which is baked into the colour we estimate the albedo from
    float shade = 1.0;
    if (!afterPack && major > 0.985) {
        shade = an.y == major ? (nw.y > 0.0 ? FaceShade.y : FaceShade.x) : an.z == major ? FaceShade.z : FaceShade.w;
    }

    // the effects of a layer are no surface: the light falls on what is behind them
    vec3 surface = scene;
    float seen = 1.0, selfLit = 0.0;
    if (PackParams.z > 0.5) {
        vec4 layers = in_picture(texelFetch(LayersSampler, pixel, 0), LayersOver);
        seen = layers.a;
        surface = clamp((scene - layers.rgb) / max(seen, 0.05), 0.0, 1.0);
        vec2 uv = (vec2(pixel) + 0.5) / ScreenSize;
        vec4 own = PackParams.w > 0.5 ? in_picture(texture(OwnLightSampler, uv), LayersOver) : vec4(0.0, 0.0, 0.0, 1.0);
        if (PackParams.z > 1.5) {
            // the pack does not show an effect to the last bit: on a dark surface, what is over would be taken for its colour
            float through = seen / max(own.a, 0.05);
            vec3 laid = layers.rgb - own.rgb * through;
            float covered = smoothstep(0.02, 0.1, max(1.0 - through, max(laid.r, max(laid.g, laid.b))));
            vec3 before = (texture(PackPictureSampler, uv).rgb - own.rgb) / max(own.a, 0.05);
            surface = mix(surface, clamp(before, 0.0, 1.0), covered);
        }
        if (PackParams.w > 0.5) {
            // most of the light of its own: beside that, what is left of the picture is the pack's bloom and no surface.
            // It shows as it does without a pack, and so is lit as it is then
            float left = dot(surface, vec3(0.2126, 0.7152, 0.0722)), glow = dot(own.rgb, vec3(0.2126, 0.7152, 0.0722));
            if (own.a > 0.999) selfLit = smoothstep(0.05, 0.3, glow / max(left + glow, 1e-4));
            surface = mix(surface, min(own.rgb, vec3(1.0)), selfLit);
        }
    }

    float fog = fogValue((IViewMat * vec4(p, 1.0)).xyz);
    vec3 unfogged = fog < 0.999 ? clamp((surface - FogColor.rgb * fog) / (1.0 - fog), 0.0, 1.0) : surface;
    // a pixel was lit at least by its own brightness over the brightest plausible albedo
    float lumaBound = dot(unfogged, vec3(0.2126, 0.7152, 0.0722)) / AlbedoMax;
    float ambient = max(light.a, dot(LightmapFloor, vec3(0.2126, 0.7152, 0.0722))) * shade;
    if (afterPack) ambient = mix(PackParams.y, ambient, selfLit);
    vec3 albedo = min(unfogged / max(max(ambient, lumaBound), 1e-4), vec3(1.0));
    vec3 added = albedo * light.rgb * (1.0 - fog);

    if (DebugMode == 1) {
        fragColor = vec4(1.0 - exp(-light.rgb), 1.0);
    } else if (DebugMode == 2) {
        fragColor = vec4(nw * 0.5 + 0.5, 1.0);
    } else if (DebugMode == 3 || DebugMode == 5) {
        fragColor = vec4(light.rgb, 1.0);
    } else if (DebugMode == 4) {
        fragColor = vec4(albedo, 1.0);
    } else {
        // what is brighter than white, which that picture may have, stays so
        fragColor = vec4((scene + max(1.0 - surface, 0.0) * (1.0 - exp(-added)) * seen) * tint, 1.0);
    }
}
