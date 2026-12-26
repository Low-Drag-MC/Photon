// How many stops less light a shader pack's tone curve pass makes of the same colour the farther away it is, see
// DistanceFade. The shader's json has to declare those of the four it uses.

uniform int Fades;
uniform sampler2D PackDepth;
uniform sampler2D ByDistance;
// the inverse of the projection the depths were drawn with
uniform mat4 ToView;

const int DISTANCES = 19;
const int SKY = DISTANCES - 1;
// log2 of the first distance and of the last before the sky, in blocks
const float NEAREST = 2.0;
const float FARTHEST = 10.5;

float distance_of(int number) {
    return exp2(mix(NEAREST, FARTHEST, float(number) / float(SKY - 1)));
}

// Of the pixel in that place of the screen.
float faded_stops(vec2 uv) {
    if (Fades == 0) return 0.0;
    float depth = texture(PackDepth, uv).r;
    if (depth >= 1.0) return texelFetch(ByDistance, ivec2(SKY, 0), 0).r;
    vec4 there = ToView * vec4(vec3(uv, depth) * 2.0 - 1.0, 1.0);
    float at = clamp((log2(length(there.xyz / there.w)) - NEAREST) / (FARTHEST - NEAREST), 0.0, 1.0) * float(SKY - 1);
    int below = min(int(at), SKY - 2);
    return mix(texelFetch(ByDistance, ivec2(below, 0), 0).r, texelFetch(ByDistance, ivec2(below + 1, 0), 0).r, at - float(below));
}
