// What is left of a particle's strain after a turn, for stuff that has a shape of its own.

#if PS_MATERIAL == PS_LIQUID

void ps_deform(int self, mat3 change, float density, vec3 fuller) {
}

#else

void ps_keepStrain(int self, mat3 strain) {
    strain = PS_MATRIX_OUT_OF_BOX(strain);
    ps_write3(self + PS_AT_STRETCH, vec3(strain[0][0], strain[1][1], strain[2][2]));
    ps_write3(self + PS_AT_SHEAR, vec3(strain[0][1], strain[1][2], strain[0][2]));
}

#if PS_MATERIAL == PS_JELLY

void ps_deform(int self, mat3 change, float density, vec3 fuller) {
    mat3 strain = ps_strain(self);
    mat3 grown = PS_ONE + change;
    strain = change + transpose(change) + change * transpose(change) + grown * strain * transpose(grown);
    // torn too far it takes on its new shape
    float most = max(max(abs(strain[0][0]), abs(strain[1][1])), abs(strain[2][2]));
    ps_keepStrain(self, strain * min(1.0, 3.0 / max(most, 1e-6)));
}

#else

// one of Jacobi's turns: afterwards nothing is left between two of the axes
void ps_turnAway(int p, int q, inout mat3 m, inout mat3 axes) {
    float between = m[p][q];
    if (abs(between) < 1e-12) return;
    float ratio = (m[q][q] - m[p][p]) / (2.0 * between);
    float t = (ratio >= 0.0 ? 1.0 : -1.0) / (abs(ratio) + sqrt(ratio * ratio + 1.0));
    float c = 1.0 / sqrt(t * t + 1.0);
    float s = t * c;
    mat3 turn = PS_ONE;
    turn[p][p] = c;
    turn[q][q] = c;
    turn[q][p] = s;
    turn[p][q] = -s;
    m = transpose(turn) * m * turn;
    axes = axes * turn;
}

void ps_deform(int self, mat3 change, float density, vec3 fuller) {
    mat3 strain = ps_strain(self);
    mat3 grown = PS_ONE + change;
    mat3 stretch = change + transpose(change) + change * transpose(change) + grown * strain * transpose(grown);
    mat3 axes = PS_ONE;
    for (int i = 0; i < 3; i++) {
        ps_turnAway(0, 1, stretch, axes);
        ps_turnAway(0, 2, stretch, axes);
        ps_turnAway(1, 2, stretch, axes);
    }
    vec3 along = 0.5 * log(max(1.0 + vec3(stretch[0][0], stretch[1][1], stretch[2][2]), 0.05));
    float yield = ps_read(self + PS_AT_YIELD);
    // What it remembers of its room is off after a while in the air. Where it is too full it is pressed for certain, and
    // where it is loose with no edge near, which looks emptier than it is, it carries nothing.
    float room = -log(max(density, 0.05));
    float loosely = -log(max(density + 0.9 * length(fuller), 0.05));
#if PS_MATERIAL == PS_SAND
    // yield is how much more room it takes than when it lies still: it carries nothing until that is used up
    float before = dot(along, vec3(1.0));
    along += yield / 3.0;
    along += min(min(room + 0.03, 0.0) - before - yield, 0.0) * step(room, -0.03) / 3.0;
    float volume = dot(along, vec3(1.0));
    vec3 shear = along - volume / 3.0;
    float sheared = length(shear);
    float loose = ps_cohesion * 0.02;
    if (volume > loose) {
        along = vec3(loose / 3.0) + shear * min(1.0, loose / max(sheared, 1e-6));
    } else {
        // the angle it can lie at
        float slope = sin(radians(clamp(ps_read(self + PS_AT_TRAIT), 0.0, 80.0)));
        float held = (loose - volume) * (3.0 * PS_SQUEEZE + 2.0 * PS_SHEAR) / (2.0 * PS_SHEAR) * 1.63299 * slope / (3.0 - slope);
        along = vec3(volume / 3.0) + shear * min(1.0, held / max(sheared, 1e-6));
    }
    yield = clamp(yield + before - dot(along, vec3(1.0)), 0.0, max(room, 0.0));
    yield = max(yield, loosely - 0.15);
#else
    // yield is how far it has been pressed together for good, which makes it harder
    float hard = clamp(ps_read(self + PS_AT_TRAIT), 0.0, 1.0);
    float before = dot(along, vec3(1.0));
    along = clamp(along, vec3(mix(-0.01, -0.04, hard) * (1.0 + 20.0 * max(yield, 0.0))), vec3(mix(0.003, 0.012, hard)));
    if (loosely > 0.5) along = max(along, vec3(0.0));
    // it can be packed, but not for ever
    along += min(min(room + 0.2, 0.0) - dot(along, vec3(1.0)), 0.0) * step(room, -0.2) / 3.0;
    yield = clamp(yield - (before - dot(along, vec3(1.0))), -0.3, 1.0);
#endif
    ps_write(self + PS_AT_YIELD, yield);
    along = exp(2.0 * along) - 1.0;
    ps_keepStrain(self, axes * mat3(vec3(along.x, 0.0, 0.0), vec3(0.0, along.y, 0.0), vec3(0.0, 0.0, along.z)) * transpose(axes));
}

#endif
#endif
