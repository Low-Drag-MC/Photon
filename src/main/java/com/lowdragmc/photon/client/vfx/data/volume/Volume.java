package com.lowdragmc.photon.client.vfx.data.volume;

import org.joml.Vector3f;

/** Numbers filling a box: a distance to some surface everywhere in it, or a flow. Not to be changed. */
public final class Volume {
    public final int width;
    public final int height;
    public final int depth;
    public final int channels;
    /** Those of a place side by side, x running fastest, then y. A place stands for the middle of its share of the box. */
    public final float[] values;
    /** The box, in blocks. */
    public final Vector3f min;
    public final Vector3f max;
    /** The smallest value of the first channel; how deep the inside of a surface gets, below zero. */
    public final float lowest;

    public Volume(int width, int height, int depth, int channels, float[] values, Vector3f min, Vector3f max) {
        if (values.length != (long) width * height * depth * channels) {
            throw new IllegalArgumentException(values.length + " numbers for " + width + "x" + height + "x" + depth + "x" + channels);
        }
        this.width = width;
        this.height = height;
        this.depth = depth;
        this.channels = channels;
        this.values = values;
        this.min = min;
        this.max = max;
        float lowest = Float.POSITIVE_INFINITY;
        for (int i = 0; i < values.length; i += channels) lowest = Math.min(lowest, values[i]);
        this.lowest = lowest;
    }

    public float get(int x, int y, int z, int channel) {
        return values[((z * height + y) * width + x) * channels + channel];
    }
}
