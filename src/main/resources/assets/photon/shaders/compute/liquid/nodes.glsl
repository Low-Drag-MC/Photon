#version 430
// Makes velocities of what the nodes were given, and has them mind what is in the way. A particle close to a wall
// leaves a part of what it has behind it. That counts for the node in front, as in a mirror, and behind the wall is
// the mirror image of what is before it: so nothing goes through, nothing gets lost and nothing is drawn towards it.
layout(local_size_x = 4, local_size_y = 4, local_size_z = 4) in;
#moj_import <photon:vfx/liquid_grid.glsl>

layout(std430, binding = 4) readonly buffer PS_Given { int ps_given[]; };
layout(std430, binding = 5) writeonly buffer PS_Nodes { vec4 ps_nodes[]; };
layout(binding = 48) uniform sampler3D ps_solid;
layout(binding = 49) uniform sampler3D ps_mirrors;

vec4 ps_givenTo(ivec3 c) {
    int at = ps_nodeAt(c) * 4;
    ivec4 given = ivec4(ps_given[at], ps_given[at + 1], ps_given[at + 2], ps_given[at + 3]);
#ifdef PS_PAIRS
    // a lower half below zero has borrowed one from the upper
    given.yw += ivec2(lessThan(given.xz, ivec2(0)));
#endif
    return vec4(given) / vec4(vec3(PS_FINE), PS_UNIT);
}

vec3 ps_mirrored(vec3 way, vec3 normal, int mirror) {
    if (mirror >= PS_CORNER) return way * (1.0 - 2.0 * abs(vec3(ps_offset(mirror - PS_CORNER))));
    return way - normal * (2.0 * dot(way, normal));
}

int ps_mirrorOf(ivec3 c) {
    return int(texelFetch(ps_mirrors, c, 0).r * 255.0 + 0.5);
}

ivec3 ps_imageOf(ivec3 c, int mirror) {
    return c + ps_offset(mirror >= PS_CORNER ? mirror - PS_CORNER : mirror);
}

// the velocity of a free node, and how full it is
vec4 ps_flowAt(ivec3 c, float solid) {
    vec4 sum = ps_givenTo(c);
    vec3 held = vec3(0.0);
    float pressed = 0.0;
    vec3 wall = vec3(0.0);
    if (solid < -0.5) {
        for (int i = 0; i < 27; i++) {
            ivec3 next = c + ps_offset(i);
            if (any(lessThan(next, ivec3(0))) || any(greaterThanEqual(next, ivec3(ps_size)))) continue;
            vec4 there = texelFetch(ps_solid, next, 0);
            if (there.w < 0.5) continue;
            int mirror = ps_mirrorOf(next);
            if (mirror == PS_NO_MIRROR || ps_imageOf(next, mirror) != c) continue;
            vec4 behind = ps_givenTo(next);
            vec3 own = ps_solidVelocity(int(there.w + 0.5), ps_worldOf(vec3(next) + 0.5)) * ps_rate;
            vec3 way = behind.xyz - own * behind.w;
            sum += vec4(ps_mirrored(way, there.xyz, mirror) + own * behind.w, behind.w);
            float into = max(-dot(way, there.xyz), 0.0) * 2.0;
            pressed += into;
            wall += there.xyz * into;
            held += own * into;
        }
    }
    if (sum.w <= 0.0) return vec4(0.0);
    vec3 velocity = sum.xyz / sum.w;
    if (pressed > 0.0 && ps_friction > 0.0) {
        held /= pressed;
        vec3 normal = pv_direction(wall);
        vec3 along = velocity - held;
        along -= normal * dot(along, normal);
        float fast = length(along);
        velocity -= along * min(1.0, ps_friction * pressed / (sum.w * max(fast, 1e-9)));
    }
    return vec4(velocity, sum.w);
}

void main() {
    ivec3 c = ivec3(gl_GlobalInvocationID);
    if (any(greaterThanEqual(c, ivec3(ps_size)))) return;
    vec4 solid = texelFetch(ps_solid, c, 0);
    vec4 flow;
    if (solid.w < 0.5) {
        flow = ps_flowAt(c, solid.w);
    } else {
        vec3 own = ps_solidVelocity(int(solid.w + 0.5), ps_worldOf(vec3(c) + 0.5)) * ps_rate;
        int mirror = ps_mirrorOf(c);
        flow = vec4(own, 1.0);
        if (mirror != PS_NO_MIRROR) {
            ivec3 image = ps_imageOf(c, mirror);
            flow = ps_flowAt(image, texelFetch(ps_solid, image, 0).w);
            // it can come off, but for as long as something behind it holds it there
            vec3 way = flow.xyz - own;
            if (flow.w > 0.9 || dot(way, solid.xyz) < 0.0) flow.xyz = own + ps_mirrored(way, solid.xyz, mirror);
        }
    }
    ps_nodes[ps_nodeAt(c)] = vec4(ps_limited(flow.xyz), flow.w);
}
