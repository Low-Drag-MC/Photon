// A gas in a box of cubic cells: see SmokeGrid, which also has the uniform block with what starts ps_.
//
// A place in the box counts in cells: cell c reaches from c to c + 1. What a cell holds is about its middle, but for
// its velocity: that is, along each axis, the one through its lower side. The outermost cells are not simulated. They
// are the air around, where the gas goes without a trace, or walls.
//
// flow: velocity in blocks a second, heat        smoke: colour times density, density

#moj_import <photon:vfx/common.glsl>

vec3 ps_velocityAt(sampler3D flow, vec3 at, vec3 size) {
    return vec3(texture(flow, (at + vec3(0.5, 0.0, 0.0)) / size).x,
            texture(flow, (at + vec3(0.0, 0.5, 0.0)) / size).y,
            texture(flow, (at + vec3(0.0, 0.0, 0.5)) / size).z);
}
