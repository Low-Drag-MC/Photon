// What plan.glsl settles for the kernels after it, and what bricks.glsl finds out for the next step and for the CPU.

layout(std430, binding = 4) PS_PLAN_ACCESS buffer PS_Plan {
    // of kernels over all cells, half as many along each axis, a quarter, and every other one along x
    uvec4 ps_groups[4];
    // the bits of floats, which have the same order when they are positive
    uint ps_mostSmoke;
    uint ps_mostHeat;
    int ps_low[3];
    int ps_high[3];
    // whether this step begins with still air and nothing in it
    uint ps_anew;
    uint ps_idle;
};

bool ps_isAnew() {
    return ps_anew != 0u && ps_later == 0;
}
