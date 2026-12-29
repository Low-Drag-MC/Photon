#version 330 core

// Evens out how far the drops are, along one axis of the picture, or a little all around to take away the marks of that. What is much nearer belongs to something else and is
// left out; what is much farther only counts as if it was a little farther, so that outlines stay round. The range
// widens along the way for surfaces seen from the side.
// (After Truong and Yuksel, "A Narrow-Range Filter for Screen-Space Fluid Rendering", 2018.)

#moj_import <photon:liquid_view.glsl>

uniform sampler2D LiquidFront;
uniform ivec2 LiquidAlong;
// the radius of a drop, and how many of those to reach
uniform vec2 LiquidReach;

out float evened;

const int MOST = 24;

// evenly spaced along a plane in the picture, which distances are not
float key(float away) {
    return liquid_parallel() ? away : -1.0 / away;
}

void main() {
    ivec2 at = ivec2(gl_FragCoord.xy);
    float here = texelFetch(LiquidFront, at, 0).r;
    evened = here;
    if (here <= 0.0) return;
    ivec2 last = ivec2(ceil(LiquidView.zw * LiquidScale)) - 1;
    bool around = LiquidAlong == ivec2(0);
    // only as far as there is as much on both sides
    ivec2 room = min(at, last - at);
    float wide = min(LiquidReach.x * LiquidReach.y * 1.6 * liquid_pixels(here) * LiquidScale, 60.0);
    wide = min(wide, float(around ? min(room.x, room.y) : room.x * LiquidAlong.x + room.y * LiquidAlong.y));
    if (wide < 0.7) return;
    int steps = around ? 12 : min(int(ceil(wide)), MOST);
    float stride = around ? 1.0 : max(wide / float(steps), 1.0);
    if (around && wide < 2.0) return;
    float apart = LiquidReach.x * 1.4;
    float low = here - apart;
    float high = here + apart;
    float sum = key(here);
    float weights = 1.0;
    for (int i = 1; i <= steps; i++) {
        // half of the 24 around it, the others are across from those
        vec2 off = around ? vec2(float((i + 2) % 5 - 2), float((i + 2) / 5)) : vec2(LiquidAlong) * float(i);
        ivec2 step_ = ivec2(floor(off * stride + 0.5));
        float there = texelFetch(LiquidFront, at + step_, 0).r;
        float across = texelFetch(LiquidFront, at - step_, 0).r;
        if (there <= 0.0) there = high;
        if (across <= 0.0) across = high;
        if (there < low || across < low) continue;
        if (there < high && across < high) {
            low = min(low, min(there, across) - apart);
            high = max(high, max(there, across) + apart);
        }
        float x = around ? 0.5 * length(off) : 2.0 * float(i) / float(steps);
        float weight = exp(-0.5 * x * x);
        sum += (key(min(there, high)) + key(min(across, high))) * weight;
        weights += 2.0 * weight;
    }
    sum /= weights;
    evened = liquid_parallel() ? sum : -1.0 / sum;
}
