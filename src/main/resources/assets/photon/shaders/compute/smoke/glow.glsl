#version 430
// How much light of the fire gets to every block of four cells a side. It spreads from one to the next, a little farther
// with every step, and gets lost in the smoke.
layout(local_size_x = 4, local_size_y = 4, local_size_z = 4) in;
#moj_import <photon:vfx/smoke_grid.glsl>

layout(binding = 48) uniform sampler3D ps_bricks;
layout(binding = 0, r16f) uniform image3D ps_glow;

// what is lost on the way through clear air
const float LOST = 0.06;
// of the light that meets smoke, what does not come out of it again
const float SWALLOWED = 0.3;

void main() {
    ivec3 c = ivec3(gl_GlobalInvocationID);
    if (any(greaterThanEqual(c, imageSize(ps_glow))) || (c.x + c.y + c.z + PS_TURN & 1) != 0) return;
    float around = 0.0;
    for (int i = 0; i < 3; i++) {
        ivec3 side = ivec3(ps_axis(i));
        around += imageLoad(ps_glow, c - side).r + imageLoad(ps_glow, c + side).r;
    }
    vec3 brick = texelFetch(ps_bricks, c, 0).rgb;
    float edge = 4.0 * ps_cell;
    float smoke = brick.b * ps_thickness * edge;
    // light goes straight on where nothing is in its way, and from one bit of smoke to another in the thick of it
    float held = 2.0 + 3.0 * smoke;
    imageStore(ps_glow, c, vec4((around + held * brick.g * edge) / (6.0 + LOST + held * SWALLOWED * smoke)));
}
