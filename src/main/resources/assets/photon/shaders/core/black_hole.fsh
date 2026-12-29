#version 330 core

// A black hole and what goes around it, drawn on a cube one block wide around it: what is behind is seen along paths
// that bend towards the hole, as light does (d2x/dt2 = -3/2 h2 x / r5, the horizon being at r = 1), through a disk of
// clouds. Of the world only what is on the screen can be seen there.

uniform sampler2D SamplerSceneColor;
uniform sampler2D SamplerSceneDepth;
uniform sampler2D SamplerNoise;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat4 U_InverseProjectionMatrix;
uniform vec4 ColorModulator;

in vec3 place;
in vec3 outwards;
flat in vec4 tint;
flat in mat4 toHole;
flat in mat4 fromHole;
flat in vec4 shape;
flat in vec4 disk;
flat in vec4 inner;
flat in vec3 middle;
flat in vec3 outer;

out vec4 fragColor;

const int STEPS = 128;
// how long one of the two patterns goes on before it is too wound up to be looked at
const float WINDS = 14.0;
const float FAR = 1e5;

float eyeAt(vec2 uv) {
    ivec2 size = textureSize(SamplerSceneDepth, 0);
    float z = texelFetch(SamplerSceneDepth, clamp(ivec2(uv * vec2(size)), ivec2(0), size - 1), 0).r;
    if (z >= 1.0) return FAR;
    vec4 view = U_InverseProjectionMatrix * vec4(0.0, 0.0, z * 2.0 - 1.0, 1.0);
    return -view.z / view.w;
}

// where on the screen it is (xy) and how far in front of the camera (z)
vec3 onScreen(vec3 at) {
    vec4 view = ModelViewMat * vec4(at, 1.0);
    vec4 clip = ProjMat * view;
    return vec3(clip.xy / max(clip.w, 1e-4) * 0.5 + 0.5, -view.z);
}

// where the way from the one to the other, in front of what is seen there and behind it, goes through it, if it does and
// not just behind its edge
bool meets(vec3 before, vec3 past, float most, out vec2 seen) {
    vec3 there;
    float deep = 1e9;
    for (int k = 0; k < 7; k++) {
        vec3 mid = (before + past) * 0.5;
        there = onScreen(mid);
        deep = there.z - eyeAt(there.xy);
        if (deep > 0.0) past = mid; else before = mid;
    }
    seen = there.xy;
    return abs(deep) < most;
}

float cloud(float angle, float r, float high, float seed) {
    vec2 at = vec2(angle * 0.31830989, log(r) * 1.7 + high * 0.09) + seed;
    float n = textureLod(SamplerNoise, at, 0.0).r;
    n += 0.45 * (textureLod(SamplerNoise, at * vec2(3.0, 3.3) + vec2(seed * 7.0, high * 0.21), 0.0).r - 0.5);
    return n + 0.2 * (textureLod(SamplerNoise, at * vec2(10.0, 11.0) + vec2(0.0, high * 0.5), 0.0).r - 0.5);
}

// how much is there, below 0 for nothing
float clouds(vec3 at, float r) {
    float edge = smoothstep(shape.z, shape.z * 1.25, r) * (1.0 - smoothstep(shape.w * 0.45, shape.w, r));
    float high = disk.x * (0.12 + 0.88 * smoothstep(shape.z, shape.w * 0.55, r)) * edge;
    float share = abs(at.y) / max(high, 1e-3);
    if (share > 1.4) return 0.0;
    float angle = atan(at.z, at.x);
    vec2 phase = fract(vec2(disk.z / WINDS) + vec2(0.0, 0.5));
    vec2 seed = floor(vec2(disk.z / WINDS) + vec2(0.0, 0.5)) * 0.37 + vec2(0.0, 0.53);
    float wound = 2.2 * WINDS * pow(r, -1.5);
    float n = mix(cloud(angle + (phase.x - 0.5) * wound, r, at.y, seed.x), cloud(angle + (phase.y - 0.5) * wound, r, at.y, seed.y), abs(2.0 * phase.x - 1.0));
    return clamp((n * 1.4 - 0.05 - share) * 1.9, 0.0, 1.0) * edge;
}

vec3 toneAt(float r) {
    float share = clamp((r - shape.z) / max(shape.w - shape.z, 1e-3), 0.0, 1.0);
    vec3 tone = mix(inner.rgb, middle, smoothstep(0.02, 0.2, share));
    tone = mix(tone, outer, smoothstep(0.12, 0.48, share));
    return tone * (0.8 + 2.4 * exp(-share * 10.0));
}

void main() {
    // the far side of the cube, so that one may be inside of it
    if (dot(place, outwards) < 0.0) discard;
    vec3 from = (toHole * vec4(0.0, 0.0, 0.0, 1.0)).xyz;
    vec3 way = mat3(toHole) * place;
    // by how much it would miss the hole if it went straight; below a certain distance none gets away
    vec3 aims = cross(from, normalize(way));
    float falls = shape.y / max(pow(dot(from, from), 1.5), 1.0), speed = 1.0 / sqrt(max(1.0 - falls * dot(aims, aims), 0.05));
    float misses = length(aims) * speed, least = 2.5980762 * shape.y, blurred = fwidth(misses);
    // how many blocks one of the lengths used here is
    float unit = length(place) / length(way);
    way = normalize(way);

    float reach = shape.x, along = dot(from, way);
    float inside = along * along - dot(from, from) + reach * reach;
    if (inside <= 0.0) discard;
    float enters = max(-along - sqrt(inside), 0.0), leaves = -along + sqrt(inside);
    if (leaves <= 0.0) discard;
    vec2 pixel = gl_FragCoord.xy / vec2(textureSize(SamplerSceneDepth, 0));
    vec3 forward = -vec3(ModelViewMat[0][2], ModelViewMat[1][2], ModelViewMat[2][2]);
    float facing = max(dot(normalize(place), forward), 1e-3);
    float scene = eyeAt(pixel);
    if (scene / (facing * unit) < enters) discard;

    vec3 at = from + way * enters, start = way;
    float noise = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
    vec3 light = vec3(0.0);
    float through = 1.0;
    bool caught = false, landed = false, hidden = false;
    way *= speed;
    vec2 seen = pixel;
    for (int i = 0; i < STEPS; i++) {
        float r = length(at);
        if (r < 1.0) {
            caught = true;
            break;
        }
        if (r > reach * 1.001 && dot(at, way) > 0.0) break;
        float fast = length(way);
        // shorter where it bends, and where there are clouds
        float flat_ = length(at.xz), step = r * (0.07 + 0.09 * smoothstep(2.0, 8.0, r));
        float off = abs(at.y) - disk.x;
        if (flat_ < shape.w && flat_ > shape.z * 0.8) step = min(step, max(off, 0.0) / max(abs(way.y) / fast, 0.02) * 0.7 + 0.28 * disk.x * (0.35 + 0.65 * smoothstep(shape.z, shape.w * 0.4, flat_)));
        // half a step on, to ask there how much it bends
        float time = step / fast;
        vec3 half_ = at + way * time * 0.5;
        float h = max(dot(half_, half_), 0.25);
        way -= half_ * (1.5 * shape.y * misses * misses * time / (h * h * sqrt(h)));
        vec3 last = at;
        at = half_ + way * time * 0.5;

        float dense = 0.0;
        vec3 within = mix(last, at, noise);
        r = length(within.xz);
        if (abs(within.y) < disk.x * 1.4 && r < shape.w && r > shape.z) dense = clouds(within, r);
        if (dense > 0.0) {
            float stops = 1.0 - exp(-dense * disk.y * 2.4 * step / max(disk.x, 0.05));
            // what is deep in it gets less of the light
            float up = within.y * sign(from.y) / disk.x;
            float lit = mix(1.0, 0.5, dense) * mix(0.55, 1.15, smoothstep(-0.6, 0.9, up)) + 0.5 * exp(-(r - shape.z) * 0.8);
            light += through * stops * toneAt(r) * lit * disk.w;
            through *= 1.0 - stops;
            if (through < 0.015) break;
        }

        vec3 there = onScreen((fromHole * vec4(at, 1.0)).xyz);
        if (there.z > 0.05 && all(lessThan(abs(there.xy - 0.5), vec2(0.5)))) {
            float behind = there.z - eyeAt(there.xy);
            if (behind > 0.0 && (hidden ? behind < step * 0.4 * unit : meets((fromHole * vec4(last, 1.0)).xyz, (fromHole * vec4(at, 1.0)).xyz, 0.05 + 0.1 * step * unit, seen))) {
                if (hidden) seen = there.xy;
                landed = true;
                break;
            }
            hidden = behind > 0.0;
        }
    }

    // light that has gone around it all but once
    float wide = max(0.008 * least, blurred), beside = (misses - least * 1.01) / wide;
    float ring = 1.8 * exp(-beside * beside) * smoothstep(0.67, 0.9, shape.y) * inner.a;
    vec3 color = light;
    float passes = through;
    way = normalize(way);
    float bent = 1.0 - dot(way, start);
    if (!caught) {
        if (!landed && through >= 0.015) {
            vec3 world = (fromHole * vec4(at, 1.0)).xyz, on = normalize(mat3(fromHole) * way);
            float ahead = dot(on, forward);
            // of what is behind the camera nothing is known: the nearest that is
            if (ahead < 0.12) on = normalize(on + forward * (0.12 - ahead));
            ahead = max(ahead, 0.12);
            seen = onScreen(world + on * FAR).xy;
            float before = 0.0, far = max(1.0, length(world) * 0.08);
            for (int i = 0; i < 16; i++) {
                vec3 there = onScreen(world + on * far);
                float deep = there.z - eyeAt(clamp(there.xy, 0.002, 0.998));
                vec2 found;
                if (deep > 0.0 && (hidden ? deep < (far - before) * 0.4 : meets(world + on * before, world + on * far, 0.1 + 0.02 * far, found))) {
                    seen = hidden ? there.xy : found;
                    break;
                }
                hidden = deep > 0.0;
                before = far;
                far = far * 1.35 + 0.5;
            }
        }
        // nothing but the picture as it is
        if (through > 0.996 && bent < 1e-6 && ring < 0.003) discard;
        vec2 past = max(abs(seen - 0.5) - 0.499, 0.0);
        // what comes by close to the hole is the whole world in a sliver, which would only flicker
        through *= mix(1.0, smoothstep(1.02, 1.75, misses / max(least, 1e-3)), smoothstep(0.3, 0.7, shape.y));
        color += through * textureLod(SamplerSceneColor, clamp(seen, 0.001, 0.999), 0.0).rgb * exp(-max(past.x, past.y) * 1.5);
    }
    color += passes * ring * mix(inner.rgb, vec3(1.0), 0.3) * disk.w;
    fragColor = vec4(color * ColorModulator.rgb * mix(vec3(1.0), tint.rgb, 1.0 - through), tint.a * ColorModulator.a);
}
