#version 150

#moj_import <photon:pack_tone.glsl>
#moj_import <photon:pack_distance.glsl>

// The depths of the patches of a region whose greys lie at the distances of DistanceFade, a row of them at each.
uniform vec2 Corner;
uniform vec2 Screen;
uniform mat4 Projection;

out vec4 fragColor;

const int GREYS = PATCH_COUNT / DISTANCES;

void main() {
    ivec2 cell = ivec2(gl_FragCoord.xy - Corner) / PATCH_SIZE;
    int number = min(patch_index(cell.y * PATCH_COLUMNS + cell.x) / GREYS, SKY);
    float depth = 1.0;
    if (number < SKY) {
        vec4 there = ToView * vec4(gl_FragCoord.xy / Screen * 2.0 - 1.0, 0.0, 1.0);
        vec4 at = Projection * vec4(normalize(there.xyz / there.w) * distance_of(number), 1.0);
        // beyond the far plane there is only the sky
        depth = min(at.z / at.w * 0.5 + 0.5, 1.0);
    }
    fragColor = vec4(depth);
}
