// What a liquid does about being squeezed and sheared. PS_MATERIAL says which kind of stuff it is.

const mat3 PS_ONE = mat3(1.0);

float ps_trace(mat3 m) {
    return m[0][0] + m[1][1] + m[2][2];
}

// Of how stiff it is by the square of how far sound gets in a turn, what goes to shearing and to squeezing: that of
// something which gets thinner by three tenths of what it is stretched.
const float PS_SHEAR = 0.2857;
const float PS_SQUEEZE = 0.4286;

#if PS_MATERIAL == PS_LIQUID

// what the stress in a particle adds to the way velocities change around it, in this turn
mat3 ps_stress(int self, mat3 change) {
    float density = clamp(ps_read(self + PS_AT_DENSITY), 0.0, PS_DENSEST);
    float pressure = density > 1.0 ? ps_stiffness * (density - 1.0) / density
            : -ps_cohesion * ps_stiffness * density * (1.0 - density);
    // so that what hits something does not bounce off it like a ball
    if (density > 1.0) pressure = max(pressure - ps_bulk * ps_trace(change), 0.0);
    // more than this would have it swing back and forth
    float viscosity = min(max(ps_read(self + PS_AT_TRAIT), 0.0) * ps_rate / ps_cell, 0.125);
    return PS_ONE * (4.0 * pressure) - (change + transpose(change)) * (4.0 * viscosity);
}

#else

// The strain of a particle, a symmetric matrix: how the squares of lengths differ from those in the shape it would like
// to have, along and across the axes.
mat3 ps_strain(int self) {
    vec3 along = ps_read3(self + PS_AT_STRETCH);
    vec3 across = ps_read3(self + PS_AT_SHEAR);
    return PS_MATRIX_INTO_BOX(mat3(along.x, across.x, across.z, across.x, along.y, across.y, across.z, across.y, along.z));
}

#if PS_MATERIAL == PS_JELLY

mat3 ps_stress(int self, mat3 change) {
    mat3 strain = ps_strain(self);
    float stiff = ps_stiffness * clamp(ps_read(self + PS_AT_TRAIT), 0.0, 1.0);
    float volume = sqrt(max(determinant(PS_ONE + strain), 0.01));
    mat3 stress = strain * (stiff * PS_SHEAR) + PS_ONE * (ps_stiffness * PS_SQUEEZE * (volume - 1.0) * volume);
    return stress * -4.0 - PS_ONE * (4.0 * ps_bulk * ps_trace(change));
}

#else

// Drucker and Prager's plasticity for sand after Klar et al. 2016, a hardening one for snow after Stomakhin et al. 2013.
mat3 ps_stress(int self, mat3 change) {
    mat3 strain = ps_strain(self);
    // its logarithm, as far as it matters
    mat3 square = strain * strain;
    strain = 0.5 * (strain - 0.5 * square + (1.0 / 3.0) * square * strain - 0.25 * square * square);
    float stiff = ps_stiffness;
#if PS_MATERIAL == PS_SNOW
    stiff *= 0.25 * clamp(exp(ps_read(self + PS_AT_YIELD) * 8.0), 0.1, 4.0);
#endif
    return (strain * (2.0 * PS_SHEAR * stiff) + PS_ONE * (PS_SQUEEZE * stiff * ps_trace(strain))) * -4.0;
}

#endif
#endif
