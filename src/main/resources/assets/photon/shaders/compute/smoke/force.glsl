#version 430
// Makes up for what the move before this one blurred, by moving its result back and looking what is missing
// (MacCormack), and adds what pushes the gas and what the particles give it.
layout(local_size_x = 4, local_size_y = 4, local_size_z = 4) in;
#moj_import <photon:vfx/smoke_grid.glsl>
#define PS_PLAN_ACCESS readonly
#moj_import <photon:vfx/smoke_plan.glsl>
#moj_import <photon:vfx/noise.glsl>

layout(binding = 48) uniform sampler3D ps_flow;
layout(binding = 49) uniform sampler3D ps_smoke;
layout(binding = 50) uniform sampler3D ps_movedFlow;
layout(binding = 51) uniform sampler3D ps_movedSmoke;
layout(binding = 52) uniform sampler3D ps_swirls;
layout(binding = 53) uniform sampler3D ps_solid;
layout(binding = 54) uniform sampler3D ps_addedSmoke;
layout(binding = 55) uniform sampler3D ps_pull;
layout(binding = 56) uniform sampler3D ps_addedHeat;
#ifdef PS_FILLS
#define PS_SPACES_ACCESS readonly
#moj_import <photon:vfx/smoke_spaces.glsl>
layout(binding = 57) uniform sampler3D ps_filled;

// has the gas get to what fills this place
vec4 filled(ivec3 c, vec4 smoke) {
    vec3 own = texelFetch(ps_filled, c / 2, 0).rgb;
    if (own.r <= 0.0) return smoke;
    vec3 at = (vec3(c) + 0.5) * 0.5 - 0.5;
    ivec3 base = ivec3(floor(at));
    float all = 0.0;
    // how far from the edge, and how deep a hole
    vec2 sum = vec2(0.0);
    for (int n = 0; n < 8; n++) {
        ivec3 corner = ivec3(n & 1, (n >> 1) & 1, n >> 2);
        vec3 there = texelFetch(ps_filled, clamp(base + corner, ivec3(0), ivec3(ps_size) / 2 - 1), 0).rgb;
        // nothing is there when a wall is in between, which this side is not to know
        if (there.r <= 0.0) continue;
        vec3 near = 1.0 - abs(at - vec3(base + corner));
        float weight = near.x * near.y * near.z;
        sum += weight * there.rb;
        all += weight;
    }
    PS_Space space = ps_spaces[int(own.g + 0.5)];
    sum /= max(all, 1e-4);
    // so that the gas next to it does not drift in before it closes
    smoke *= exp(-min(sum.y, 1.0) * 6.0 * ps_step);
    float left = sum.x;
    if (space.manner.w > 0.0 && left < space.manner.w + space.manner.y) {
        vec3 slope;
        float bump = pv_octaves(0, (ps_noiseCorner + (vec3(c) + 0.5) * ps_cell) * ps_turbulenceDetail * 0.7 + vec3(0.0, ps_time * 0.15, 0.0), 2, 2.0, 0.5, slope);
        // it seldom gets beyond half of what it could
        left -= space.manner.w * clamp(0.5 + bump, 0.0, 1.0);
    }
    float part = clamp(left / max(space.manner.y, 1e-3), 0.0, 1.0);
    float lacks = max(space.color.a * part * exp(-sum.y) - smoke.a, 0.0) * (1.0 - exp(-space.manner.x * ps_step));
    return smoke + vec4(space.color.rgb, 1.0) * lacks;
}
#endif

layout(binding = 0, rgba16f) writeonly uniform image3D ps_nextFlow;
layout(binding = 1, rgba16f) writeonly uniform image3D ps_nextSmoke;

int solidAt(ivec3 c) {
    return int(texelFetch(ps_solid, ps_clamped(c), 0).r * 255.0 + 0.5);
}

// a correction beyond what is around the place would only add ripples
float corrected(float moved, float missing, float low, float high) {
    float better = moved + 0.5 * missing;
    return better < low || better > high ? moved : better;
}

// what the eight cells around a place have at least and at most
void range(sampler3D volume, vec3 at, out vec4 low, out vec4 high) {
    ivec3 base = ivec3(floor(at - 0.5));
    low = high = texelFetch(volume, ps_clamped(base), 0);
    for (int n = 1; n < 8; n++) {
        vec4 v = texelFetch(volume, ps_clamped(base + ivec3(n & 1, (n >> 1) & 1, n >> 2)), 0);
        low = min(low, v);
        high = max(high, v);
    }
}

// back up the slope of how fast it turns, so that small swirls do not die out
vec3 tightened(vec3 at) {
    vec3 slope;
    for (int i = 0; i < 3; i++) {
        slope[i] = texture(ps_swirls, (at + ps_axis(i)) / ps_size).w - texture(ps_swirls, (at - ps_axis(i)) / ps_size).w;
    }
    float steepness = length(slope);
    return steepness < 1e-5 ? vec3(0.0) : cross(slope / steepness, texture(ps_swirls, at / ps_size).xyz);
}

void main() {
    ivec3 c = ivec3(gl_GlobalInvocationID);
    vec3 middle = vec3(c) + 0.5;
    float cells = ps_step / ps_cell;
    vec4 flow = texelFetch(ps_movedFlow, c, 0);
    vec4 smoke = texelFetch(ps_movedSmoke, c, 0);
    vec4 low, high;

    if (!ps_isAnew()) {
        ivec3 before = ivec3(ps_shift);
        vec4 was = texelFetch(ps_flow, ps_clamped(c + before), 0);
        for (int i = 0; i < 3; i++) {
            vec3 at = middle - 0.5 * ps_axis(i);
            vec3 there = at + ps_shift;
            vec3 way = ps_velocityAt(ps_flow, there - ps_velocityAt(ps_flow, there, ps_size) * (0.5 * cells), ps_size) * cells;
            vec3 from = at - way + ps_shift;
            if (!ps_isWithin(from) || !ps_isWithin(at + way)) continue;
            float back = texture(ps_movedFlow, (at + way + 0.5 * ps_axis(i)) / ps_size)[i];
            range(ps_flow, from + 0.5 * ps_axis(i), low, high);
            flow[i] = corrected(flow[i], was[i] - back, low[i], high[i]);
        }
        vec3 at = middle + ps_shift;
        vec3 way = ps_velocityAt(ps_flow, at - ps_velocityAt(ps_flow, at, ps_size) * (0.5 * cells), ps_size) * cells;
        if (ps_isWithin(at - way) && ps_isWithin(middle + way)) {
            range(ps_flow, at - way, low, high);
            flow.w = corrected(flow.w, was.w - texture(ps_movedFlow, (middle + way) / ps_size).w, low.w, high.w);
            range(ps_smoke, at - way, low, high);
            vec4 missing = texelFetch(ps_smoke, ps_clamped(c + before), 0) - texture(ps_movedSmoke, (middle + way) / ps_size);
            vec4 better = smoke + 0.5 * missing;
            // all four or none, or the colour would shift
            if (better.a >= low.a && better.a <= high.a) smoke = clamp(better, low, high);
        }
    }

    // heat, density
    vec2 here = vec2(texelFetch(ps_movedFlow, c, 0).w, texelFetch(ps_movedSmoke, c, 0).a);
    vec3 noise = vec3(0.0);
    if (ps_turbulence > 0.0) {
        noise = pv_curlNoise((ps_noiseCorner + middle * ps_cell) * ps_turbulenceDetail, 2, 2.0, 0.5, ps_time * ps_turbulenceSpeed) * ps_turbulence;
    }
    int solid = solidAt(c);
    for (int i = 0; i < 3; i++) {
        vec3 at = middle - 0.5 * ps_axis(i);
        ivec3 other = ps_clamped(c - ivec3(ps_axis(i)));
        vec2 gas = 0.5 * (here + vec2(texelFetch(ps_movedFlow, other, 0).w, texelFetch(ps_movedSmoke, other, 0).a));
        float push = ps_up[i] * (ps_buoyancy * gas.x - ps_weight * gas.y) + ps_wind[i];
        push += noise[i] * clamp((abs(gas.x) + gas.y) * 4.0, 0.0, 1.0);
        if (ps_vorticity > 0.0 && !ps_isAnew()) push += ps_vorticity * ps_cell * tightened(at + ps_shift)[i];
        vec4 pull = texture(ps_pull, at / ps_size);
        float speed = (flow[i] + ps_step * (push + pull[i])) / (1.0 + ps_step * (pull.w + ps_drag));
        int beside = solidAt(c - ivec3(ps_axis(i)));
        if (solid != 0 || beside != 0) speed = ps_solidVelocity(solid != 0 ? solid : beside, (ps_toWorld * vec4(ps_corner + at * ps_cell, 1.0)).xyz)[i];
        flow[i] = pv_isNaN(speed) ? 0.0 : clamp(speed, -PS_FASTEST, PS_FASTEST);
    }
    if (solid != 0 || ps_isOuter(c)) {
        flow.w = 0.0;
        smoke = vec4(0.0);
    } else {
        // heat, and how fast what is there is taken away
        vec2 added = texture(ps_addedHeat, middle / ps_size).rg;
        flow.w = (flow.w + ps_step * added.r) * exp(-(ps_cooling + added.g) * ps_step);
        smoke = (smoke + ps_step * texture(ps_addedSmoke, middle / ps_size)) * exp(-(ps_dissipation + added.g) * ps_step);
#ifdef PS_FILLS
        smoke = filled(c, smoke);
#endif
        if (pv_isNaN(flow.w + dot(smoke, vec4(1.0)))) {
            flow.w = 0.0;
            smoke = vec4(0.0);
        }
    }
    imageStore(ps_nextFlow, c, flow);
    imageStore(ps_nextSmoke, c, smoke);
}
