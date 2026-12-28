// How much of its glow a gas has at a heat, when it has all of it at another.
float ps_fire(float heat, float most) {
    return clamp((heat / most - 0.12) / 0.88, 0.0, 1.0);
}
