package com.lowdragmc.photon.client.vfx.runtime;

import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * Where an effect is at some moment.
 *
 * @param localToWorld to coordinates counted from {@code origin}, a world position near it: that is what keeps the
 *                     floats on the GPU exact far away
 */
public record VFXPose(Matrix4f localToWorld, Vector3d origin) {

    private static final double GRID = 16;
    /** How far from its origin an effect gets before it takes another one. */
    private static final double REACH = 40;

    /**
     * The pose of an object whose own coordinates may count from far away.
     *
     * @param origin what {@code localToWorld} counts from
     * @param last   the origin it had before, which it keeps while that is near
     */
    public static VFXPose near(Matrix4f localToWorld, Vector3d origin, @Nullable Vector3d last) {
        var pose = new VFXPose(new Matrix4f(localToWorld), origin);
        var place = pose.place();
        if (!place.isFinite()) return pose;
        if (last != null && Math.abs(place.x - last.x) < REACH && Math.abs(place.y - last.y) < REACH && Math.abs(place.z - last.z) < REACH) {
            return pose.from(last);
        }
        return pose.from(new Vector3d(Math.rint(place.x / GRID) * GRID, Math.rint(place.y / GRID) * GRID, Math.rint(place.z / GRID) * GRID));
    }

    /** Where in the world the object is. */
    public Vector3d place() {
        return new Vector3d(origin).add(localToWorld.m30(), localToWorld.m31(), localToWorld.m32());
    }

    /** The same pose counted from another origin. */
    VFXPose from(Vector3d other) {
        if (other.equals(origin)) return this;
        var offset = offset(origin, other);
        var matrix = new Matrix4f(localToWorld);
        matrix.setTranslation(matrix.m30() + offset.x, matrix.m31() + offset.y, matrix.m32() + offset.z);
        return new VFXPose(matrix, other);
    }

    /** What to add to a position counted from {@code from} to have it counted from {@code to}. */
    static Vector3f offset(Vector3d from, Vector3d to) {
        return new Vector3f((float) (from.x - to.x), (float) (from.y - to.y), (float) (from.z - to.z));
    }

    /** Between {@code this} and {@code next}, which counts from the same origin. Meant for the way of one step. */
    VFXPose towards(VFXPose next, float share) {
        return share >= 1f ? next : new VFXPose(localToWorld.lerp(next.localToWorld, share, new Matrix4f()), next.origin);
    }
}
