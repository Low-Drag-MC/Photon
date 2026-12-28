package com.lowdragmc.photon.client.vfx.grid;

import org.joml.Vector3f;

/**
 * The cells of an emitter that is a grid: as many particles that are there from the start, side by side in a box about
 * the middle of the effect. A cell's slot is its number, counted along x, then y, then z.
 *
 * @param size  of the box, in blocks
 * @param moves whether cells leave their places when they have a velocity
 * @param lasts seconds until the grid ends by itself, 0 to have it go on for as long as the effect does
 */
public record GridShape(int x, int y, int z, Vector3f size, boolean moves, float lasts) {
    /** Along one axis. */
    public static final int MOST = 1024;

    /** One that is a single cell thick, as a picture: which axes its columns and rows go along. */
    public record Sheet(int across, int down) {
    }

    public int cells() {
        return x * y * z;
    }

    public int count(int axis) {
        return axis == 0 ? x : axis == 1 ? y : z;
    }

    /** Along one that is a single cell thick there is nothing to tell apart. */
    public boolean spans(int axis) {
        return count(axis) > 1;
    }

    public int axes() {
        return (spans(0) ? 1 : 0) + (spans(1) ? 1 : 0) + (spans(2) ? 1 : 0);
    }

    public float cell(int axis) {
        return size.get(axis) / count(axis);
    }

    public boolean isSheet() {
        return axes() == 2;
    }

    public Sheet sheet() {
        return new Sheet(spans(0) ? 0 : 1, spans(2) ? 2 : 1);
    }
}
