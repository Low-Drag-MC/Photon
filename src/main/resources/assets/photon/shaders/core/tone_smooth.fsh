#version 150

#moj_import <photon:pack_tone.glsl>

// The measured table without its folds: a patch on a bright spot must not make a channel go down where its
// value goes up. Halfway between the highest so far and the lowest from here on, along each channel's own axis.
uniform sampler2D Measured;

out vec4 fragColor;

vec3 measured(ivec3 level) {
    return clamp(texelFetch(Measured, ivec2(level.g * TONE_LEVELS + level.b, level.r), 0).rgb, 0.0, 1.0);
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    ivec3 here = ivec3(pixel.y, pixel.x / TONE_LEVELS, pixel.x % TONE_LEVELS);
    vec3 highest = vec3(0.0);
    vec3 lowest = vec3(1.0);
    for (int i = 0; i < TONE_LEVELS; i++) {
        vec3 along = vec3(measured(ivec3(i, here.gb)).r, measured(ivec3(here.r, i, here.b)).g, measured(ivec3(here.rg, i)).b);
        ivec3 place = ivec3(i);
        highest = mix(highest, max(highest, along), lessThanEqual(place, here));
        lowest = mix(lowest, min(lowest, along), greaterThanEqual(place, here));
    }
    fragColor = vec4((highest + lowest) * 0.5, 1.0);
}
