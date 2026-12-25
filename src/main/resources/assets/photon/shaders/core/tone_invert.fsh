#version 150

#moj_import <photon:pack_tone.glsl>

// The table the other way round, walked a little closer every frame from last frame's answer. Packs mix the
// channels, so all three are solved together. Colours the pack cannot show end at the nearest it gets to.
uniform sampler2D Table;
uniform sampler2D Previous;
uniform vec2 Range;
uniform vec2 PreviousRange;
// The cells that also start over in this frame, 0 to TURNS - 1: when the pack's exposure moves, an answer may end up
// where the table is flat, and nothing there shows the way back. -1 for all of them, without looking at the last ones.
uniform int Turn;

out vec4 fragColor;

const int TURNS = 16;
const int STEPS = 2;
// from the nearest grey it takes about this many to where more change nothing
const int STEPS_FROM_GREY = 16;
const float TOP = float(TONE_LEVELS - 1);
const float REACH = 0.5;
const float LONGEST_STEP = 3.0;
const float DAMPING = 2e-5;
// below this, in shown brightness per level, the table says nothing about the way
const float FLAT = 0.002;
// a new start has to be this much better, or colours beyond the pack's reach would jump between equals
const float BETTER = 0.01;

bool take(inout vec3 level, inout vec3 shown, vec3 goal, vec3 tried) {
    tried = clamp(tried, 0.0, TOP);
    vec3 there = tone_shown(Table, tried);
    // equals are taken too: that is what crosses the flat parts
    if (distance(there, goal) > distance(shown, goal)) return false;
    level = tried;
    shown = there;
    return true;
}

void walk(inout vec3 level, inout vec3 shown, vec3 goal, int steps) {
    for (int i = 0; i < steps; i++) {
        vec3 missing = goal - shown;
        mat3 slope;
        for (int c = 0; c < 3; c++) {
            float reach = missing[c] > 0.0 ? REACH : -REACH;
            if (level[c] + reach < 0.0 || level[c] + reach > TOP) reach = -reach;
            vec3 at = level;
            at[c] += reach;
            slope[c] = (tone_shown(Table, at) - shown) / reach;
        }
        mat3 rows = transpose(slope);
        vec3 change = inverse(rows * slope + mat3(DAMPING)) * (rows * missing);
        for (int c = 0; c < 3; c++) {
            if (abs(slope[c][c]) < FLAT) change[c] = sign(missing[c]);
        }
        change *= min(1.0, LONGEST_STEP / max(max(abs(change.r), abs(change.g)), max(abs(change.b), 1e-6)));
        if (take(level, shown, goal, level + change) || take(level, shown, goal, level + change * 0.3)
                || take(level, shown, goal, level + change * 0.1)) continue;
        for (int c = 0; c < 3; c++) {
            vec3 at = level;
            at[c] += sign(missing[c]);
            take(level, shown, goal, at);
        }
    }
}

// Rain leaves bumps in the table, and a walk that has far to go ends at the first of them. All the greys are looked at,
// so none of it is in the way. The darker one of equals: none may shine brighter for nothing.
void walk_from_grey(out vec3 level, out vec3 shown, vec3 goal) {
    level = vec3(0.0);
    shown = tone_shown(Table, level);
    for (int i = 1; i < TONE_LEVELS; i++) {
        vec3 there = tone_shown(Table, vec3(i));
        if (distance(there, goal) >= distance(shown, goal) - BETTER) continue;
        level = vec3(i);
        shown = there;
    }
    walk(level, shown, goal, STEPS_FROM_GREY);
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec3 goal = vec3(pixel.y, pixel.x / TONE_GOALS, pixel.x % TONE_GOALS) / float(TONE_GOALS - 1) * TONE_WHITE;
    vec3 level, shown;
    if (Turn < 0) {
        walk_from_grey(level, shown, goal);
    } else {
        level = tone_level(tone_value(texelFetch(Previous, pixel, 0).rgb, PreviousRange), Range);
        shown = tone_shown(Table, level);
        walk(level, shown, goal, STEPS);
        if ((pixel.x + pixel.y * 7) % TURNS == Turn) {
            vec3 again, shownAgain;
            walk_from_grey(again, shownAgain, goal);
            if (distance(shownAgain, goal) < distance(shown, goal) - BETTER) level = again;
        }
    }
    fragColor = vec4(level, 1.0);
}
