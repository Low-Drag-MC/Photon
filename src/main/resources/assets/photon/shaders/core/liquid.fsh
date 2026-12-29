#version 330 core

// What the surface of a liquid looks like, or that of loose stuff, once it is known how far it is.

#moj_import <fog.glsl>
#moj_import <photon:lit_particle.glsl>
#moj_import <photon:liquid_view.glsl>

uniform sampler2D LiquidFront;
uniform sampler2D LiquidGrain;
uniform sampler2D LiquidColors;
uniform sampler2D LiquidAmounts;
uniform sampler2D LiquidLight;
uniform sampler2D SamplerSceneColor;
uniform sampler2D SamplerSceneDepth;
uniform sampler2D Sampler2;

uniform mat4 ModelViewMat;
// whether it is of grains, whether the scene is known, whether it shows in it, whether the pictures are half as large
uniform ivec4 LiquidKind;
// what a block of it leaves of white light, how much faster than that
uniform vec4 LiquidTint;
// murk, refraction, mirroring, shine
uniform vec4 LiquidClear;
// colour of the foam, how sharp its edge is
uniform vec4 LiquidFoam;
// size, relief, sparkle, and how rough a liquid is
uniform vec4 LiquidGrains;
uniform float LiquidSmooth;
uniform float LiquidFroth;
uniform vec4 SunTowards;
uniform vec4 SunLight;
uniform vec4 SkyZenith;
uniform vec4 SkyHorizon;

uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;
uniform int FogShape;

out vec4 fragColor;

float frontAt(vec2 pixel) {
    vec2 most = ceil(LiquidView.zw * LiquidScale) - 1.0;
    ivec2 nearest = ivec2(clamp(pixel * LiquidScale, vec2(0.0), most));
    float here = texelFetch(LiquidFront, nearest, 0).r;
    if (LiquidKind.w == 0 || here <= 0.0) return here;
    // between the four around it, but not across an outline
    vec2 at = pixel * LiquidScale - 0.5;
    vec2 off = fract(at);
    float sum = 0.0;
    float weights = 0.0;
    for (int i = 0; i < 4; i++) {
        ivec2 corner = ivec2(i & 1, i >> 1);
        float there = texelFetch(LiquidFront, ivec2(clamp(floor(at) + vec2(corner), vec2(0.0), most)), 0).r;
        if (there <= 0.0 || abs(there - here) > LiquidSmooth * 2.0) continue;
        vec2 near = mix(1.0 - off, off, vec2(corner));
        sum += there * near.x * near.y;
        weights += near.x * near.y;
    }
    return weights > 1e-4 ? sum / weights : here;
}

// the way along the surface for a step in the picture, on the side where it goes on evenly
vec3 slope(vec2 pixel, vec2 way, vec3 place, float away) {
    float a = frontAt(pixel + way);
    float b = frontAt(pixel - way);
    if (a > 0.0 && b > 0.0 && max(abs(a - away), abs(b - away)) < LiquidSmooth * 0.5) return liquid_place(pixel + way, a) - liquid_place(pixel - way, b);
    if (a <= 0.0 && b <= 0.0) return liquid_place(pixel + way, away) - place;
    if (b <= 0.0 || a > 0.0 && abs(a - away) < abs(b - away)) return liquid_place(pixel + way, a) - place;
    return place - liquid_place(pixel - way, b);
}

// how much of what is around a pixel is not part of the same surface
float outline(vec2 pixel, float away) {
    float off = 2.0 / LiquidScale;
    vec4 around = vec4(frontAt(pixel + vec2(off, 0.0)), frontAt(pixel - vec2(off, 0.0)), frontAt(pixel + vec2(0.0, off)), frontAt(pixel - vec2(0.0, off)));
    vec4 other = max(vec4(lessThanEqual(around, vec4(0.0))), smoothstep(LiquidSmooth * 0.5, LiquidSmooth, around - away));
    return min(dot(other, vec4(0.5)), 1.0);
}

vec3 toWorld(vec3 way) {
    return way * mat3(ModelViewMat);
}

vec3 sky(vec3 way) {
    vec3 color = mix(SkyHorizon.rgb, SkyZenith.rgb, smoothstep(0.0, 0.6, way.y));
    return mix(color, SkyHorizon.rgb * 0.4, smoothstep(0.02, -0.35, way.y));
}

vec2 seenAt(vec3 place) {
    vec4 clip = ProjMat * vec4(place, 1.0);
    return clip.xy / max(clip.w, 1e-4) * 0.5 + 0.5;
}

float worldAt(vec2 at) {
    return liquid_undepth(texture(SamplerSceneDepth, liquid_inWindow(at * LiquidView.zw, SamplerSceneDepth)).r);
}

vec3 colorAt(vec2 at) {
    return texture(SamplerSceneColor, liquid_inWindow(at * LiquidView.zw, SamplerSceneColor)).rgb;
}

// what of the picture a ray runs into, and how sure that is
vec4 mirrored(vec3 from, vec3 way) {
    float before = 0.0;
    float t = 0.12;
    for (int i = 0; i < 20; i++) {
        vec3 at = from + way * t;
        float away = liquid_away(at);
        if (away < 0.06) break;
        vec2 seen = seenAt(at);
        if (any(lessThan(seen, vec2(0.0))) || any(greaterThan(seen, vec2(1.0)))) break;
        float over = away - worldAt(seen);
        if (over > 0.0) {
            // it may as well have passed behind something
            float sure = 1.0 - smoothstep(0.5, 1.0, over / ((t - before) * 1.5 + 0.15));
            if (sure <= 0.0) return vec4(0.0);
            float low = before;
            float high = t;
            for (int k = 0; k < 4; k++) {
                float half_ = 0.5 * (low + high);
                vec3 there = from + way * half_;
                if (liquid_away(there) > worldAt(seenAt(there))) high = half_;
                else low = half_;
            }
            seen = seenAt(from + way * high);
            vec2 rim = smoothstep(vec2(0.0), vec2(0.08), min(seen, 1.0 - seen));
            return vec4(colorAt(seen), rim.x * rim.y * sure);
        }
        before = t;
        t *= 1.27;
    }
    return vec4(0.0);
}

float glint(vec3 normal, vec3 towards, vec3 light, float rough) {
    float power = clamp(2.0 / (rough * rough * rough * rough) - 2.0, 4.0, 2400.0);
    vec3 between = towards + light;
    float facing = clamp(dot(normal, between) * inversesqrt(max(dot(between, between), 1e-8)), 0.0, 1.0);
    return pow(facing, power) * (power + 8.0) / 25.0;
}

// Like photon_surface_light, with what shines back to the eye.
void lamps(vec3 place, vec3 normal, vec3 towards, float rough, out vec3 spread, out vec3 shine) {
    spread = vec3(0.0);
    shine = vec3(0.0);
    if (LitParticleParams.x < 0.5) return;
    ivec2 cluster = photon_cluster(ivec2(gl_FragCoord.xy), -place.z);
    for (int k = 0; k < cluster.y; k++) {
        vec4 t0, t1, t2, t3;
        photon_fetchLight(photon_clusterLight(cluster.x + k), t0, t1, t2, t3);
        vec3 off = t0.xyz - place;
        float d2 = dot(off, off);
        float strength = photon_attenuation(d2, t0.w);
        if (strength <= 0.0) continue;
        vec3 l = off * inversesqrt(max(d2, 1e-6));
        strength *= photon_spot(l, t1, t2, t3);
        if (strength <= 0.0) continue;
        strength *= photon_visibility(t3, -off, sqrt(d2));
        spread += t1.rgb * strength * max((dot(normal, l) + 0.4) / 1.4, 0.0);
        shine += t1.rgb * min(strength, 1.0) * glint(normal, towards, l, max(rough, 0.2)) * step(0.0, dot(normal, l));
    }
    float peak = max(spread.r, max(spread.g, spread.b));
    if (peak > 0.0) spread *= LitParticleParams.y * (1.0 - exp(-peak)) / peak;
    shine = min(shine * LitParticleParams.y, vec3(8.0));
}

// where drops lie over each other theirs even out, so that what is left is made more of
float bubbles(float sum, float foam) {
    return clamp((sum / max(foam, 1e-4) - 0.5) * 2.2 * LiquidFroth + 0.5, 0.0, 1.0);
}

float bubblesAt(vec2 at) {
    return bubbles(texture(LiquidLight, at).b, texture(LiquidAmounts, at).y);
}

void main() {
    vec2 pixel = gl_FragCoord.xy - LiquidView.xy;
    float away = frontAt(pixel);
    if (away <= 0.0) discard;
    // that of the sums, which only take up a corner of their textures
    vec2 at = pixel * LiquidScale * 0.5 / vec2(textureSize(LiquidColors, 0));
    vec4 colors = texture(LiquidColors, at);
    vec4 amounts = texture(LiquidAmounts, at);
    // next to something closer the colors count for little, but there is as much of it
    float cover = max(smoothstep(0.02, 0.2, colors.w), smoothstep(0.03, 0.3, amounts.x / LiquidSmooth)) * clamp(amounts.w / max(colors.w, 1e-4), 0.0, 1.0);
    if (cover < 0.004) discard;
    vec3 own = colors.rgb / max(colors.w, 1e-4);
    float foam = clamp(amounts.y / max(colors.w, 1e-4), 0.0, 1.0);
    float glow = clamp(amounts.z / max(colors.w, 1e-4), 0.0, 1.0);
    vec4 light_ = texture(LiquidLight, at);
    vec2 lit = clamp(light_.rg / max(colors.w, 1e-4), 0.0, 1.0);
    // white that is on its own is soft
    cover *= mix(1.0, max(smoothstep(0.02, 0.6, colors.w), smoothstep(0.5, 1.2, amounts.x / LiquidSmooth)), foam);

    vec3 place = liquid_place(pixel, away);
    float step_ = max(1.0 / LiquidScale, floor(LiquidSmooth * liquid_pixels(away) * 0.06));
    vec3 normal = cross(slope(pixel, vec2(step_, 0.0), place, away), slope(pixel, vec2(0.0, step_), place, away));
    vec3 towards = liquid_parallel() ? -RayAhead.xyz : normalize(RayEye.xyz - place);
    normal = dot(normal, normal) > 1e-20 ? normalize(normal) : towards;
    if (dot(normal, towards) < 0.0) normal = -normal;

    vec2 texel = (lit * 15.0 + 0.5) / 16.0;
    vec3 blockLight = texture(Sampler2, vec2(texel.x, 0.5 / 16.0)).rgb;
    vec3 skyLight = max(texture(Sampler2, texel).rgb - blockLight, vec3(0.0));
    float open = lit.y * lit.y;
    vec3 sun = mat3(ModelViewMat) * SunTowards.xyz;
    vec3 color;
    float solid = 1.0;
    if (LiquidKind.x == 1) {
        vec4 grain = texelFetch(LiquidGrain, ivec2(pixel * LiquidScale), 0);
        vec3 rough = normalize(normal + (grain.xyz * 2.0 - 1.0) * (LiquidGrains.y * 0.8));
        vec3 spread, shine;
        lamps(place, rough, towards, 0.6, spread, shine);
        float side = max((dot(rough, sun) + 0.15) / 1.15, 0.0);
        float shade = 0.27 + 0.15 * toWorld(normal).y + 0.64 * side * side;
        vec3 surface = own * (1.0 + (grain.w - 0.5) * LiquidGrains.y * 0.7);
        color = surface * (blockLight + skyLight * shade + spread);
        float twinkle = fract(grain.w * 13.0 + dot(toWorld(towards), vec3(5.0, 9.0, 7.0)));
        color += SunLight.rgb * (smoothstep(0.97, 1.0, twinkle) * step(0.7, grain.x) * LiquidGrains.z * open * side * 4.0);
        color = mix(color, own * (0.55 + 0.45 * max(dot(rough, towards), 0.0)), glow);
    } else {
        vec3 spread, shine;
        lamps(place, normal, towards, LiquidGrains.w, spread, shine);
        float turned = dot(normal, sun);
        float side = 0.42 + 0.14 * toWorld(normal).y + 0.5 * max((turned + 0.25) / 1.25, 0.0);
        vec3 light = blockLight + skyLight * side + spread;
        vec3 tint = own * LiquidTint.rgb;
        float much = amounts.x;
        vec3 behind = vec3(0.0);
        if (LiquidKind.y == 1) {
            vec2 seen = pixel / LiquidView.zw;
            float world = worldAt(seen);
            much = min(much, max(world - away, 0.0) * length(place - RayEye.xyz) / max(away, 1e-3));
            vec3 on = normalize(mix(-towards, refract(-towards, normal, 0.75), LiquidClear.y));
            vec2 bent = clamp(seenAt(place + on * clamp(much, 0.02, 1.5)), vec2(0.001), vec2(0.999));
            // what stands in front of it is not behind it
            behind = colorAt(worldAt(bent) > away ? bent : seen);
        }
        vec3 through = pow(clamp(tint, vec3(0.004), vec3(1.0)), vec3(much * LiquidTint.w));
        float murk = 1.0 - exp(-much * LiquidClear.x * 2.0);
        // the deeper it goes the more of its own color it has, and where it is thin the sun comes through from behind
        float deep = 1.0 - exp(-much * 4.0);
        vec3 clouded = own * mix(vec3(1.0), LiquidTint.rgb, deep) * light + own * SunLight.rgb * (0.35 * open * (1.0 - deep) * max(-turned, 0.0));
        color = behind * through * (1.0 - murk) + clouded * murk;
        if (LiquidKind.y == 0) solid = 1.0 - (1.0 - murk) * dot(through, vec3(1.0 / 3.0));

        float width = 0.5 * (1.0 - LiquidFoam.w) + 0.02;
        if (foam > 0.01) {
            float froth = bubbles(light_.b, amounts.y);
            vec2 next = 1.0 / vec2(textureSize(LiquidLight, 0));
            vec2 rise = vec2(bubblesAt(at + vec2(next.x, 0.0)) - bubblesAt(at - vec2(next.x, 0.0)), bubblesAt(at + vec2(0.0, next.y)) - bubblesAt(at - vec2(0.0, next.y)));
            vec3 bumpy = normalize(normal - vec3(rise * 0.7, 0.0));
            float white = 0.3 + 0.2 * toWorld(bumpy).y + 0.65 * max((dot(bumpy, sun) + 0.3) / 1.3, 0.0);
            foam = smoothstep(0.5 - width, 0.5 + width, foam + (froth - 0.5) * 0.7 * min(foam * 3.0, 1.0));
            color = mix(color, LiquidFoam.rgb * (blockLight + skyLight * white + spread) * (0.72 + 0.33 * froth), foam * 0.94);
        }
        float facing = clamp(dot(normal, towards), 0.0, 1.0);
        color = mix(color, own * (0.4 + 0.6 * facing * facing), glow);
        float mirror = clamp((0.02 + 0.98 * pow(1.0 - facing, 5.0)) * LiquidClear.z, 0.0, 1.0) * (1.0 - 0.9 * foam) * (1.0 - glow)
                * clamp(much * 40.0, 0.25, 1.0);
        // what would show there is other parts of the liquid, and nobody knows those
        if (mirror > 0.1) mirror = mix(mirror, 0.1, outline(pixel, away));
        vec3 back = reflect(-towards, normal);
        vec3 shown = sky(toWorld(back)) * open + blockLight * 0.12;
        if (LiquidKind.y == 1 && LiquidKind.z == 1 && mirror > 0.03) {
            vec4 found = mirrored(place, back);
            shown = mix(shown, found.rgb, found.a);
        }
        color = mix(color, shown, mirror);
        solid = mix(solid, 1.0, mirror);
        float rough = max(LiquidGrains.w, foam);
        color += (SunLight.rgb * (min(glint(normal, towards, sun, rough), 60.0) * open * step(0.0, dot(normal, sun))) + shine)
                * ((0.02 + 0.98 * pow(1.0 - facing, 5.0)) * LiquidClear.w * (1.0 - foam));
    }

    vec3 around = toWorld(place);
    float far = fog_distance(around, FogShape);
    float fog = far <= FogStart ? 0.0 : (far < FogEnd ? smoothstep(FogStart, FogEnd, far) : 1.0) * FogColor.a;
    color = mix(color, FogColor.rgb * solid, fog);
    // the bloom would make a large square of one pixel that is not a number
    fragColor = any(isnan(color)) || any(isinf(color)) ? vec4(0.0) : vec4(color, solid) * cover;
    gl_FragDepth = liquid_depth(away);
}
