#moj_import <photon:vfx/common.glsl>

// Winds in a frame of their own: xyz the air's velocity, w how much of a hold it has there, 0 where there is none.

// A whirl standing on its foot, y up along it: draws in at the bottom, lifts along its wall, throws out at the top.
vec4 pv_funnel(vec3 p, float height, float foot, float top, float around, float lift, float pull) {
    float h = p.y / max(height, 1e-4), in01 = clamp(h, 0.0, 1.0);
    float wall = max(mix(foot, top, in01 * sqrt(in01)), 1e-3);
    float r = length(p.xz), x = r / wall;
    vec2 away = r > 1e-5 ? p.xz / r : vec2(0.0);
    float rises = lift * exp(-1.2 * (x - 0.8) * (x - 0.8)) * (1.0 - smoothstep(0.85, 1.1, h));
    float out_ = pull * clamp(2.0 * (1.0 - x), -1.0, 1.0) + rises * 1.5 * sqrt(in01) * (top - foot) / max(height, 1e-4) + abs(lift) * smoothstep(0.8, 1.0, h);
    // it reaches farther where it draws in
    float far = 2.0 + 3.0 * exp(-4.0 * in01);
    float holds = (1.0 - smoothstep(far, 2.0 * far, x)) * (1.0 - smoothstep(1.0, 1.3, h)) * (1.0 - smoothstep(0.0, max(foot, 0.1), -p.y));
    vec2 wind = away * out_ + vec2(away.y, -away.x) * (around * (x < 1.0 ? x : 1.0 / x));
    return vec4(wind.x, rises, wind.y, holds);
}

// A jet from the origin along y that hits a wall at some distance and spreads over it.
vec4 pv_jet(vec3 p, float radius, float speed, float wall, float reach) {
    radius = max(radius, 1e-3);
    float r = length(p.xz), left = wall - p.y;
    vec2 away = r > 1e-5 ? p.xz / r : vec2(0.0);
    // the stream itself widens a little on its way, and slows down in front of the wall
    float wide = radius * (1.0 + 0.08 * max(p.y, 0.0) / radius);
    float core = exp(-pow(r / wide, 4.0)) * (radius / wide);
    float along = core * (smoothstep(0.0, 2.0 * radius, left) - clamp(-left / radius, 0.0, 1.0));
    // what arrives has to go somewhere: a layer along the wall, thicker and slower the farther out
    float x = r / radius, thick = radius * (0.45 + 0.12 * x);
    float spreads = (x < 1.0 ? x * (2.0 - x) : 1.0 / x) * exp(-pow(max(left, 0.0) / thick, 2.0));
    float gone = clamp((min(p.y, wall) + r) / max(reach, 1e-3), 0.0, 1.0);
    float holds = (1.0 - gone * gone) * clamp(2.0 * max(core * step(0.0, p.y), min(spreads * 2.0, 1.0)), 0.0, 1.0) * step(-radius, left);
    vec2 wind = away * spreads * speed;
    return vec4(wind.x, (along - 0.12 * spreads) * speed, wind.y, holds);
}
