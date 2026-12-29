// What water looks like from close by, for kernels and for photon:water alike. Places and lengths are in blocks.

#moj_import <photon:vfx/common.glsl>

// less water than this is a dry place
const float PV_DRY = 0.004;

const int PV_RIPPLES = 14;

float pv_rippleTurns(int i) {
    return 1.52 + float(i) * 1.14;
}

// The waves that are always there cross each other, each shorter than the one before. How high one is, and how it rises along x and z.
vec3 pv_ripple(int i, vec2 at, float time) {
    float n = float(i), turn = n * 2.399;
    vec2 way = vec2(cos(turn), sin(turn));
    vec2 bent = at + 0.35 * vec2(sin(at.y * 1.7 + time * 0.6 + turn), cos(at.x * 1.5 - time * 0.5 + turn));
    float turns = pv_rippleTurns(i), phase = dot(bent, way) * turns + time * (0.9 + 0.25 * n);
    return vec3(sin(phase), cos(phase) * turns * way) * (0.03 / (1.4 + n * (0.5 + 0.16 * n)));
}

// how much of one a surface made of cells this large can show; the rest is up to whoever draws it
float pv_rippleShare(int i, float cell) {
    return 1.0 - smoothstep(0.08, 0.17, pv_rippleTurns(i) * cell / 6.2831853);
}

float pv_ripples(vec2 at, float time, float cell) {
    float sum = 0.0;
    for (int i = 0; i < PV_RIPPLES; i++) {
        float share = pv_rippleShare(i, cell);
        if (share <= 0.0) break;
        sum += pv_ripple(i, at, time).x * share;
    }
    return sum;
}

// the lines light is gathered in on the ground, 0 to about 2
float pv_lightNet(vec2 at, float time) {
    vec2 nets = vec2(0.0);
    for (int i = 0; i < 6; i++) {
        float n = float(i), turn = n * 2.399;
        vec2 bent = at + 0.3 * vec2(sin(at.y * 1.9 + time * 0.6 + turn), cos(at.x * 1.7 - time * 0.5 + turn));
        float wave = sin(dot(bent, vec2(cos(turn), sin(turn))) * (2.85 + 1.425 * n) + time * (0.9 + 0.2 * n));
        nets += (i & 1) == 0 ? vec2(wave, 0.0) : vec2(0.0, wave);
    }
    vec2 lines = pow(max(1.0 - abs(nets) * 0.42, 0.0), vec2(5.0));
    return lines.x + lines.y;
}

// bubbles side by side, one to a unit: 0 on the borders between them, up to about 1 in their middles
float pv_bubbles(vec2 at) {
    ivec2 cell = ivec2(floor(at));
    vec2 within = at - floor(at);
    float nearest = 8.0, next = 8.0;
    for (int n = 0; n < 9; n++) {
        ivec2 step = ivec2(n % 3, n / 3) - 1;
        uvec3 luck = pv_hash3(uvec3(cell + step, 7));
        float d = length(vec2(step) + vec2(pv_unit(luck.x), pv_unit(luck.y)) - within);
        next = min(next, max(d, nearest));
        nearest = min(nearest, d);
    }
    return next - nearest;
}

// how much of a place foam covers, all of it where there is much and lace where there is less, and how thick it is there
vec2 pv_lace(vec2 at, float foam) {
    float holes = min(pv_bubbles(at) * 1.05 + pv_bubbles(at * 2.7 + 3.1) * 0.55, 1.0);
    return vec2(smoothstep(holes - 0.12, holes + 0.12, foam) * smoothstep(0.02, 0.3, foam), clamp((foam - holes) * 1.6, 0.0, 1.0));
}

// Waves one after the other along x, in turns, no two of them the same: from about -1 to 1. y goes along their fronts.
float pv_swell(vec2 at, float turns, float irregular) {
    float bent = irregular * 1.6 * sin(at.y * 0.4 + turns * 0.084);
    float phase = turns - at.x + bent;
    return (sin(phase) * (1.0 - irregular * 0.3 * (1.0 - sin(turns * 0.24))) + irregular * 0.7 * sin(turns * 1.677 - (at.x - bent) * 1.7)) / (1.0 + irregular * 0.7);
}
