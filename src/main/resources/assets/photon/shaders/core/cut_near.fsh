#version 150

#moj_import <photon:pack_distance.glsl>

// A pack's scene as if all of it was near, for every colour to show as the same wherever it is; and the way back.
uniform sampler2D Scene;
// the way back: what became of the near one
uniform sampler2D Near;
uniform int Back;

out vec4 fragColor;

const float LARGEST = 65000.0;
// of what a half cannot tell apart, and there is no more to a colour in the packed formats
const float SAME = 0.001;

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    float left = exp2(-faded_stops(gl_FragCoord.xy / vec2(textureSize(Scene, 0))));
    vec3 near = min(texelFetch(Scene, pixel, 0).rgb * left, LARGEST);
    if (Back == 1) {
        vec3 now = texelFetch(Near, pixel, 0).rgb;
        // untouched pixels keep their bits
        if (all(lessThanEqual(abs(now - near), near * SAME + 1e-6))) discard;
        near = min(now / left, LARGEST);
    }
    fragColor = vec4(near, 1.0);
}
