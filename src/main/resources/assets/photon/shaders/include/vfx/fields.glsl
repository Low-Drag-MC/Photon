// Photon's force fields: see ForceFieldData. MIRRORS ForceFieldObject.applyLocal, which counts in ticks.
// A field is 58 vec4: to the world, from it, two of settings, and for each of its six functions 16 pairs of a lowest
// and a highest value over the life of a particle.

const int PD_FIELD = 58;
const float PD_TICKS = 20.0;
const float PD_FORCE = 0.05;

float pd_fieldValue(int field, int function, float life) {
    float x = clamp(life, 0.0, 1.0) * 15.0;
    int k = min(int(x), 14);
    int at = field * PD_FIELD + 10 + function * 8;
    vec4 a = pd_field[at + (k >> 1)];
    vec4 b = pd_field[at + (k + 1 >> 1)];
    vec2 range = mix((k & 1) == 0 ? a.xy : a.zw, (k & 1) == 0 ? b.zw : b.xy, x - float(k));
    return range.x == range.y ? range.x : mix(range.x, range.y, pv_random(uint(field * 8 + function) + 0xF1E1Du));
}

vec3 pd_withLength(vec3 v, float l) {
    float now = length(v);
    return now > 0.0 ? v * (l / now) : vec3(0.0);
}

// the velocity after a step in all of them, in world axes and blocks a second
vec3 pd_applyFields(vec3 world, vec3 velocity, float size, float life, float dt, float multiplier) {
    vec3 v = velocity / PD_TICKS;
    float ticks = dt * PD_TICKS;
    for (int i = 0; i < pd_fieldCount; i++) {
        int at = i * PD_FIELD;
        mat4 toWorld = mat4(pd_field[at], pd_field[at + 1], pd_field[at + 2], pd_field[at + 3]);
        mat4 toField = mat4(pd_field[at + 4], pd_field[at + 5], pd_field[at + 6], pd_field[at + 7]);
        vec4 range = pd_field[at + 8];
        vec4 swirl = pd_field[at + 9];
        vec3 p = (toField * vec4(world, 1.0)).xyz;
        int shape = int(range.x);
        float r = shape == 0 ? length(p) : shape == 1 ? (p.y < 0.0 ? 1e30 : length(p))
                : shape == 2 ? max(length(p.xz), abs(p.y)) : max(abs(p.x), max(abs(p.y), abs(p.z)));
        float end = range.z;
        float start = min(range.y, end);
        if (end <= 0.0 || pv_isNaN(r) || r > end) continue;
        float strength = (r <= start ? 1.0 : 1.0 - (r - start) / (end - start)) * multiplier;
        if (strength == 0.0) continue;

        vec3 direction = vec3(pd_fieldValue(i, 0, life), pd_fieldValue(i, 1, life), pd_fieldValue(i, 2, life));
        v += pd_withLength(mat3(toWorld) * direction, length(direction)) * PD_FORCE * strength * ticks;

        float gravity = pd_fieldValue(i, 3, life);
        if (gravity != 0.0 && dot(p, p) > 1e-8) {
            vec3 pull = normalize(p) * (range.w * end) - p;
            if (dot(pull, pull) > 1e-8) v += pd_withLength(mat3(toWorld) * pull, 1.0) * gravity * PD_FORCE * strength * ticks;
        }

        float speed = pd_fieldValue(i, 4, life);
        if (speed != 0.0) {
            vec2 anchor = swirl.yz * vec2(pv_random(uint(i) + 0xF1E2Du), pv_random(uint(i) + 0xF1E3Du)) * 2.0 - swirl.yz;
            vec2 radial = p.xz - anchor;
            if (dot(radial, radial) > 1e-8) {
                vec3 around = pd_withLength(mat3(toWorld) * vec3(-radial.y, 0.0, radial.x), 1.0) * speed * PD_FORCE;
                v += around * strength * ticks;
                v = mix(v, around, clamp(swirl.x * strength * ticks, 0.0, 1.0));
            }
        }

        float drag = pd_fieldValue(i, 5, life);
        if (drag > 0.0) {
            int by = int(swirl.w);
            float k = drag * strength * ((by & 1) != 0 ? size : 1.0) * ((by & 2) != 0 ? length(v) : 1.0);
            v *= max(0.0, 1.0 - k * PD_FORCE * ticks);
        }
    }
    return v * PD_TICKS;
}
