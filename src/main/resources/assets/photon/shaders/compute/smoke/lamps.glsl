#version 430
// What light of the lamps around gets to each place in the smoke, for every other cell: the strongest of them have to come
// through the smoke and past what is solid, all of them past the blocks where they have a map of those.
layout(local_size_x = 4, local_size_y = 4, local_size_z = 4) in;
#moj_import <photon:vfx/smoke_grid.glsl>
#moj_import <photon:dynamic_light_math.glsl>

layout(binding = 48) uniform sampler3D ps_smoke;
layout(binding = 49) uniform sampler3D ps_bricks;
layout(binding = 50) uniform sampler3D ps_solid;
layout(binding = 51) uniform sampler2D ps_lampMaps;
layout(binding = 0, rgba16f) writeonly uniform image3D ps_lamps;

// see photon_mapVisibilityWorld
float mapped(int map, vec3 fromLamp, float distance) {
    ivec2 tile = ivec2(map % ps_lampMapsPerRow, map / ps_lampMapsPerRow);
    ivec2 texel = tile * ps_lampMapSize + clamp(ivec2(photon_octEncode(fromLamp) * float(ps_lampMapSize)), ivec2(0), ivec2(ps_lampMapSize - 1));
    return clamp((texelFetch(ps_lampMaps, texel, 0).r - distance) * 2.0 + 1.0, 0.0, 1.0);
}

// what is left of the light of a lamp so many blocks away
float through(vec3 at, vec3 way, float away) {
    vec3 cells = mat3(ps_fromWorld) * way / ps_cell;
    float blocks = 1.0 / max(length(cells), 1e-6);
    float smoke = 0.0, gone = 0.0, stride = blocks;
    for (int i = 0; i < 11 && gone < away; i++) {
        float now = min(stride, away - gone);
        vec3 there = at + cells * (gone + 0.5 * now);
        if (any(lessThan(there, vec3(0.0))) || any(greaterThan(there, ps_size))) break;
        // a lamp may sit in a block of its own
        if (away - gone > 1.0 && texelFetch(ps_solid, ps_clamped(ivec3(there)), 0).r > 0.0) return 0.0;
        smoke += textureLod(ps_smoke, there / ps_size, 0.0).a * now;
        gone += now;
        stride *= 1.3;
    }
    float depth = smoke * ps_thickness;
    return max(exp(-depth), 0.55 * exp(-0.25 * depth));
}

void main() {
    ivec3 c = ivec3(gl_GlobalInvocationID);
    if (any(greaterThanEqual(c, imageSize(ps_lamps)))) return;
    if (texelFetch(ps_bricks, c / 2, 0).r <= PS_NOTHING) {
        imageStore(ps_lamps, c, vec4(0.0));
        return;
    }
    vec3 at = (vec3(c) + 0.5) * 2.0;
    vec3 world = (ps_toWorld * vec4(ps_corner + at * ps_cell, 1.0)).xyz;
    vec3 toEye = pv_direction(ps_lampEye - world);
    vec3 sum = vec3(0.0);
    for (int i = 0; i < ps_lampCount; i++) {
        vec3 toLamp = ps_lampAt[i].xyz - world;
        float square = dot(toLamp, toLamp);
        float much = photon_attenuation(square, ps_lampAt[i].w);
        if (much <= 0.0) continue;
        float away = sqrt(square);
        vec3 way = toLamp / max(away, 1e-4);
        much *= photon_spot(way, ps_lampColor[i], ps_lampWay[i], ps_lampMore[i]);
        if (much <= 0.0) continue;
        int map = int(ps_lampMore[i].y) - 1;
        if (map >= 0) much *= mapped(map, -toLamp, away);
        if (i < ps_lampShadows && much > 0.0) much *= through(at, way, away);
        sum += ps_lampColor[i].rgb * much * 0.5 * (1.0 + photon_phase(dot(-way, toEye), ps_lampScattering));
    }
    float peak = max(sum.r, max(sum.g, sum.b));
    imageStore(ps_lamps, c, vec4(peak <= 0.0 ? vec3(0.0) : sum * (ps_lampStrength * (1.0 - exp(-peak)) / peak), 0.0));
}
