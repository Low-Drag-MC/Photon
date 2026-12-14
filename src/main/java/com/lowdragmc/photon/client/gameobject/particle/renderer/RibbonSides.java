package com.lowdragmc.photon.client.gameobject.particle.renderer;

import java.util.Arrays;

/** Keeps a flat two-sided ribbon (Trail, Ara Trail) from folding over at turns too tight for its width. */
final class RibbonSides {

    private RibbonSides() {
    }

    /**
     * How far each side of a flat ribbon may reach (0..1, {@code sides[2k]} the + side, {@code sides[2k + 1]} the - side)
     * so it never folds over: a side reaching past the neighbour's section line, on the inside of a turn sharper than
     * the segment is long, is pulled in to where it meets that line, seen along the two points' mean normal.
     * {@code facing} is the sign of (offset × segment) · normal a camera-facing ribbon must keep (-1 for a negative
     * width), 0 for one that doesn't face the camera; a point whose section is turned the other way is pinched to 0.
     */
    static void scales(float[] positions, float[] offsets, float[] normals, int count, float facing, float[] sides) {
        Arrays.fill(sides, 0, 2 * count, 1f);
        for (int k = 0; k + 1 < count; k++) {
            int a = 3 * k, b = a + 3;
            float dx = positions[b] - positions[a], dy = positions[b + 1] - positions[a + 1], dz = positions[b + 2] - positions[a + 2];
            float nx = normals[a] + normals[b], ny = normals[a + 1] + normals[b + 1], nz = normals[a + 2] + normals[b + 2];
            float ax = offsets[a], ay = offsets[a + 1], az = offsets[a + 2];
            float bx = offsets[b], by = offsets[b + 1], bz = offsets[b + 2];
            float aa = ax * ax + ay * ay + az * az, bb = bx * bx + by * by + bz * bz, nn = nx * nx + ny * ny + nz * nz;
            if (facing != 0f) {
                float dn = (dx * dx + dy * dy + dz * dz) * nn;
                if (!leans(facing * triple(ax, ay, az, dx, dy, dz, nx, ny, nz), 1e-10f * dn * aa)) {
                    sides[2 * k] = sides[2 * k + 1] = 0f;
                }
                if (!leans(facing * triple(bx, by, bz, dx, dy, dz, nx, ny, nz), 1e-10f * dn * bb)) {
                    sides[2 * k + 2] = sides[2 * k + 3] = 0f;
                }
            }
            float across = triple(ax, ay, az, bx, by, bz, nx, ny, nz);
            // parallel section lines never meet (this also skips a zero-thickness end)
            if (!(across * across > 1e-8f * aa * bb * nn)) continue;
            // the + side of k meets b's line at t / across (the - side at -t); the + side of b meets k's line at u / across
            float t = triple(dx, dy, dz, bx, by, bz, nx, ny, nz);
            float u = triple(dx, dy, dz, ax, ay, az, nx, ny, nz);
            reach(sides, 2 * k, t, across);
            reach(sides, 2 * k + 1, -t, across);
            reach(sides, 2 * k + 2, u, across);
            reach(sides, 2 * k + 3, -u, across);
        }
    }

    /** {@code triple > sqrt(squaredMargin)}, without the root. */
    private static boolean leans(float triple, float squaredMargin) {
        return triple > 0f && triple * triple > squaredMargin;
    }

    /** Pulls the side in to {@code numerator / across} when that lies in (0, its current reach); divides only then. */
    private static void reach(float[] sides, int index, float numerator, float across) {
        float limit = sides[index] * across;
        if (across > 0f ? numerator > 0f && numerator < limit : numerator < 0f && numerator > limit) {
            sides[index] = numerator / across;
        }
    }

    /** (a × b) · c */
    private static float triple(float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz) {
        return (ay * bz - az * by) * cx + (az * bx - ax * bz) * cy + (ax * by - ay * bx) * cz;
    }

    /** A side's cross-ribbon texture coordinate when the side only reaches {@code side} of the way: cut about the middle. */
    static float cut(float v, float mid, float side) {
        return mid + (v - mid) * side;
    }
}
