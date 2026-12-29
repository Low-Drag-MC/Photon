package com.lowdragmc.photon.client.vfx.data.points;

import java.util.Random;
import org.joml.Vector3f;

/**
 * Points with a colour each, as something was scanned.
 *
 * @param places three numbers each
 * @param colors red in the lowest byte, then green, blue and alpha
 */
public record PointCloud(float[] places, int[] colors, Vector3f low, Vector3f high) {
    public static final PointCloud EMPTY = new PointCloud(new float[0], new int[0], new Vector3f(), new Vector3f());

    public static PointCloud of(float[] places, int[] colors) {
        if (colors.length == 0) return EMPTY;
        var low = new Vector3f(Float.MAX_VALUE);
        var high = new Vector3f(-Float.MAX_VALUE);
        for (int i = 0; i < places.length; i++) {
            int axis = i % 3;
            low.setComponent(axis, Math.min(low.get(axis), places[i]));
            high.setComponent(axis, Math.max(high.get(axis), places[i]));
        }
        return new PointCloud(places, colors, low, high);
    }

    public int count() {
        return colors.length;
    }

    /** What had z pointing up. */
    PointCloud stoodUp() {
        var turned = new float[places.length];
        for (int i = 0; i < places.length; i += 3) {
            turned[i] = places[i];
            turned[i + 1] = places[i + 2];
            turned[i + 2] = -places[i + 1];
        }
        return of(turned, colors);
    }

    /** Stands on the middle of its bottom, a block along its longest side. */
    PointCloud fitted() {
        var size = high.sub(low, new Vector3f());
        float longest = Math.max(size.x, Math.max(size.y, size.z));
        if (!(longest > 0)) return this;
        var fitted = new float[places.length];
        var foot = new Vector3f((low.x + high.x) / 2, low.y, (low.z + high.z) / 2);
        for (int i = 0; i < places.length; i++) fitted[i] = (places[i] - foot.get(i % 3)) / longest;
        return of(fitted, colors);
    }

    /** The same each time. Any number of them from the first on is then all over it. */
    PointCloud shuffled() {
        var luck = new Random(count());
        var places = this.places.clone();
        var colors = this.colors.clone();
        for (int i = count() - 1; i > 0; i--) {
            int other = luck.nextInt(i + 1);
            for (int axis = 0; axis < 3; axis++) {
                float place = places[i * 3 + axis];
                places[i * 3 + axis] = places[other * 3 + axis];
                places[other * 3 + axis] = place;
            }
            int color = colors[i];
            colors[i] = colors[other];
            colors[other] = color;
        }
        return new PointCloud(places, colors, low, high);
    }
}
