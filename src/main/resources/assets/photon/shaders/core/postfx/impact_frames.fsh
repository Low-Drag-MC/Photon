#version 150

// The pictures a drawn fight shows for a few frames when a blow lands: ink on paper around Center, and what is in the
// CustomMask as white or black figures. Progress (0 to 1) goes through all of them, Picture > 0 holds one:
// 1 speed lines, 2 paper, 3 ink, 4 burst, 5 ring of strokes, 6 rays from where the blow goes, 7 blot, 8 what is left.
// Flashes 0 leaves out the empty ones and shows the others for longer.

uniform sampler2D DiffuseSampler;
uniform sampler2D MaskSampler;
uniform vec2 ScreenSize;
uniform float Progress;
uniform float Picture;
uniform vec2 Center;
uniform vec2 Direction;
uniform float Size;
uniform vec3 Ink;
uniform vec3 Paper;
uniform float Seed;
uniform float Flashes;
uniform float MaskFilter;

in vec2 texCoord;
out vec4 fragColor;

const float TURN = 6.2831853;
const int BEATS = 16;
const int ORDER[BEATS] = int[BEATS](1, 1, 2, 3, 3, 4, 4, 5, 3, 3, 3, 6, 6, 7, 8, 1);
const int CALM[BEATS] = int[BEATS](1, 1, 1, 1, 1, 4, 4, 4, 4, 4, 6, 6, 6, 6, 6, 6);

float seed;
float aspect;
vec2 blow;

float hash(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = p - i;
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y);
}

float cloud(vec2 p) {
    return noise(p) * 0.5 + noise(p * 2.03 + 7.1) * 0.27 + noise(p * 4.1 + 3.7) * 0.15 + noise(p * 8.3 + 1.9) * 0.08;
}

// a: 0 to 1 once around
float around(float a, float n, float which) {
    float x = a * n;
    float i = floor(x);
    float f = x - i;
    float row = which * 17.31 + seed;
    return mix(hash(vec2(i, row)), hash(vec2(mod(i + 1.0, n), row)), f * f * (3.0 - 2.0 * f));
}

// the same, longer than wide: drawn out from the middle
float drawn(float a, float r, float n, float along, float which) {
    float y = log2(max(r, 1e-3)) * along + which * 9.7;
    float i = floor(y);
    float f = y - i;
    return mix(around(a, n, which + i * 0.37), around(a, n, which + (i + 1.0) * 0.37), f * f * (3.0 - 2.0 * f));
}

float tooth(float a, float n, float which) {
    float x = a * n + hash(vec2(which, seed + 3.0));
    float i = mod(floor(x), n);
    float f = fract(x);
    float peak = 0.3 + 0.4 * hash(vec2(i, which * 5.3 + seed));
    float rise = f < peak ? f / peak : (1.0 - f) / (1.0 - peak);
    float high = hash(vec2(i, which * 11.9 + seed + 1.0));
    return rise * high * high;
}

// long thin points of all lengths, 0 to 1
float spikes(float a, float n, float which) {
    return max(max(tooth(a, n, which), 0.85 * tooth(a, floor(n * 1.73), which + 0.3)), 0.55 * tooth(a, floor(n * 3.1), which + 0.6));
}

float inside(float edge, float r) {
    return smoothstep(0.0015, -0.0015, r - edge);
}

float matches(ivec2 at) {
    float id = texelFetch(MaskSampler, clamp(at, ivec2(0), textureSize(MaskSampler, 0) - 1), 0).r * 255.0;
    return MaskFilter < 0.5 ? step(0.5, id) : step(abs(id - MaskFilter), 0.5);
}

// p: from the middle, in screen heights
float figure(vec2 p) {
    vec2 at = (Center + p * Size / vec2(aspect, 1.0)) * vec2(textureSize(MaskSampler, 0)) - 0.5;
    ivec2 i = ivec2(floor(at));
    vec2 f = at - floor(at);
    float covered = mix(mix(matches(i), matches(i + ivec2(1, 0)), f.x), mix(matches(i + ivec2(0, 1)), matches(i + ivec2(1, 1)), f.x), f.y);
    return smoothstep(0.35, 0.65, covered);
}

// its outline torn outwards
float torn(vec2 p, float r, float a, float much) {
    float pull = much * max(spikes(a, 74.0, 40.0) - 0.25, 0.0);
    return max(figure(p), figure(p * (1.0 - pull / max(r, 0.02))));
}

// how much ink or paper there is in a direction: rays of all widths, and points where a limit rises along them
float streaks(float a, float r, float which) {
    return drawn(a, r, 24.0, 0.7, which) * 0.42 + drawn(a, r, 71.0, 0.6, which + 0.2) * 0.3 + drawn(a, r, 190.0, 0.4, which + 0.4) * 0.18 + around(a, 470.0, which + 0.6) * 0.1;
}

float speedLines(vec2 p, float r, float a) {
    float fine = mix(around(a, 1500.0, 1.0), around(a, 3000.0, 2.0), smoothstep(0.4, 1.0, r) * 0.7);
    float tone = mix(0.13, 0.43, smoothstep(0.2, 0.85, fine)) * mix(0.6, 1.25, streaks(a, r, 3.0) * 1.6 - 0.3);
    float edge = 0.26 + 0.05 * around(a, 6.0, 4.0) + 0.075 * spikes(a, 120.0, 5.0);
    float smoke = 0.6 + 0.3 * cloud(p * 5.0 + seed) + 0.14 * smoothstep(0.12, 0.3, r) - 0.14 * smoothstep(0.55, 0.9, around(a, 240.0, 6.0)) * smoothstep(0.16, 0.3, r);
    tone = mix(tone, smoke, inside(edge, r));
    // ink behind whom it hits
    vec2 q = p - blow * 0.17 - vec2(0.0, 0.07);
    float b = atan(q.y, q.x) / TURN + 0.5;
    float blot = 0.075 + 0.12 * cloud(q * 9.0 + seed * 3.0) + 0.04 * spikes(b, 34.0, 7.0);
    tone = mix(tone, 0.0, inside(blot, length(q)));
    vec2 small = p + blow * 0.09 - vec2(0.0, 0.06);
    tone = mix(tone, 0.0, smoothstep(0.62, 0.64, cloud(small * vec2(12.0, 19.0) + seed * 2.0) + 0.3 - 2.2 * length(small)));
    return mix(tone, 1.0, figure(p));
}

float burst(vec2 p, float r, float a) {
    // most of it goes with the blow and back
    float side = abs(dot(p, blow)) / max(r, 1e-3);
    float much = streaks(a, r, 10.0) - 0.76 * smoothstep(0.03, 0.8, r / (0.62 + 0.75 * side));
    float hair = around(a, 900.0, 12.0);
    float grey = mix(0.12, 0.8, smoothstep(-0.2, 0.0, much + 0.05 * hair)) * mix(0.6, 1.0, smoothstep(0.3, 0.7, hair));
    float tone = grey * smoothstep(-0.2, -0.16, much + 0.13 * (around(a, 90.0, 13.0) - 0.5) + 0.05 * hair);
    tone = max(tone, smoothstep(0.78, 0.9, around(a, 620.0, 14.0)) * 0.5 * smoothstep(0.3, 0.8, r));
    tone = mix(tone, 1.0, smoothstep(-0.012, 0.012, much));
    tone = mix(tone, 0.0, torn(p, r, a, 0.06));
    tone = mix(tone, 0.0, inside(0.018 + 0.17 * spikes(a, 17.0, 17.0), r));
    return mix(tone, 1.0, inside(0.008 + 0.035 * spikes(a, 9.0, 18.0), r));
}

float strokes(float r, float a, float n, float which) {
    float x = a * n;
    float i = floor(x);
    float at = 0.3 + 0.05 * around(a, 5.0, 21.0) + 0.05 * hash(vec2(i, seed + which));
    float reach = 0.04 + 0.12 * hash(vec2(i, seed + which + 1.0));
    float t = (r - at) / reach;
    if (t < 0.0 || t > 1.0) return 0.0;
    float wide = (0.16 + 0.26 * hash(vec2(i, seed + which + 3.0))) * min(1.0, min(t * 7.0, (1.0 - t) * 2.2));
    return smoothstep(0.08, -0.08, abs(fract(x) - 0.5) - wide) * step(0.12, hash(vec2(i, seed + which + 2.0)));
}

float ring(vec2 p, float r, float a) {
    // not a circle, and paler on one side
    float squeezed = length(p * vec2(1.06, 0.94) + vec2(0.01, 0.0));
    float ink = max(strokes(squeezed, a, 190.0, 22.0), strokes(squeezed, a, 263.0, 25.0));
    ink *= mix(0.45, 1.0, smoothstep(0.25, 0.5, around(a, 4.0, 28.0)));
    float hatch = smoothstep(0.1, 0.2, drawn(a, r, 250.0, 1.0, 29.0) - 0.75 * noise(p * 6.0 + seed) + 0.12);
    return 1.0 - max(ink, torn(p, r, a, 0.05) * hatch);
}

float rays(vec2 p, float r, float a) {
    float with = dot(p, blow) / max(r, 1e-3);
    float limit = mix(1.35, 0.42, smoothstep(-0.35, 0.75, with));
    float much = streaks(a, r, 30.0) - 0.95 + 0.68 * smoothstep(limit * 0.5, limit * 2.1, r) + 0.17 * tooth(a, 61.0, 32.0);
    float ink = smoothstep(-0.008, 0.008, much);
    ink *= 1.0 - 0.85 * smoothstep(0.62, 0.8, around(a, 900.0, 33.0)) * smoothstep(0.0, 0.1, much);
    float white = smoothstep(0.62, 0.7, drawn(a, r, 210.0, 0.6, 34.0)) * smoothstep(0.02, 0.09, r);
    float man = torn(p, r, a, 0.06) * (1.0 - white);
    man = max(man, inside(0.012 + 0.07 * spikes(a, 19.0, 35.0), r));
    return 1.0 - max(ink, man);
}

float blot(vec2 p, float r, float a) {
    float with = dot(p, blow) / max(r, 1e-3);
    float far = mix(0.05, 0.27, smoothstep(-0.2, 0.8, with));
    float edge = 0.09 + 0.04 * around(a, 6.0, 50.0) + far * spikes(a, 37.0, 51.0) * mix(0.35, 1.2, around(a, 9.0, 54.0)) + 0.03 * spikes(a, 120.0, 52.0);
    float ink = inside(edge, r);
    float back = inside(0.12 + 0.12 * spikes(a, 90.0, 53.0), r) * smoothstep(0.1, -0.6, with) * 0.45;
    return 1.0 - max(ink, back);
}

float left(vec2 p, float r, float a) {
    float dashes = smoothstep(0.58, 0.72, noise(vec2(p.x * 14.0, p.y * 150.0) + seed)) * smoothstep(0.35, 0.6, noise(p * 9.0 + seed * 2.0));
    return 1.0 - 0.55 * figure(p) * dashes;
}

float draw(int picture, vec2 uv) {
    vec2 p = (uv - Center) * vec2(aspect, 1.0) / max(Size, 0.01);
    float r = length(p);
    float a = atan(p.y, p.x) / TURN + 0.5;
    if (picture == 1) return speedLines(p, r, a);
    if (picture == 4) return burst(p, r, a);
    if (picture == 5) return ring(p, r, a);
    if (picture == 6) return rays(p, r, a);
    if (picture == 7) return blot(p, r, a);
    return left(p, r, a);
}

void main() {
    vec4 texel = texture(DiffuseSampler, texCoord);
    int beat = clamp(int(Progress * float(BEATS)), 0, BEATS - 1);
    int picture = Picture >= 0.5 ? int(Picture + 0.5) : Flashes < 0.5 ? CALM[beat] : ORDER[beat];
    aspect = ScreenSize.x / max(ScreenSize.y, 1.0);
    seed = floor(fract(Seed * 0.618034) * 97.0) + float(picture);
    blow = length(Direction) > 0.05 ? normalize(Direction) : vec2(1.0, 0.0);
    float tone = 0.0;
    if (picture == 2) {
        tone = 1.0;
    } else if (picture != 3) {
        // fine lines: each pixel is four
        vec2 px = 1.0 / ScreenSize;
        tone += draw(picture, texCoord + px * vec2(-0.125, -0.375));
        tone += draw(picture, texCoord + px * vec2(0.375, -0.125));
        tone += draw(picture, texCoord + px * vec2(0.125, 0.375));
        tone += draw(picture, texCoord + px * vec2(-0.375, 0.125));
        tone *= 0.25;
    }
    fragColor = vec4(mix(Ink, Paper, clamp(tone, 0.0, 1.0)), texel.a);
}
