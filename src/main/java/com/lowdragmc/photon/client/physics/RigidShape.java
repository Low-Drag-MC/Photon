package com.lowdragmc.photon.client.physics;

import com.lowdragmc.photon.client.collision.ColliderTarget;
import com.lowdragmc.photon.client.collision.Surface;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * One of the shapes of a rigid body, where it is now: whatever its surface says, a ball or a capsule along its y axis
 * if it has a radius, or else a box.
 *
 * @param id       stays the same, and is no other's
 * @param center   in the world; it turns around that
 * @param extent   half the size of the box; how far a capsule's line reaches either way, in y
 * @param velocity of the center, in blocks a second
 * @param spin     the axis it turns around, as long as the radians a second
 */
public record RigidShape(long id, Object body, Vector3d center, Quaternionf turn, Vector3f extent, float radius, @Nullable Surface surface, Vector3f velocity, Vector3f spin) {
    /** As it is at the end of the tick that moved it, for {@link com.lowdragmc.photon.client.collision.CollisionScene}. */
    public ColliderTarget target() {
        var turned = turn.get(new Matrix3f());
        var axes = new double[]{turned.m00, turned.m01, turned.m02, turned.m10, turned.m11, turned.m12, turned.m20, turned.m21, turned.m22};
        // apart from those of the colliders of an effect, which take less than that
        long index = (id * 0x9E3779B97F4A7C15L >>> 5) | 1L << 58;
        var target = surface != null ? ColliderTarget.surface(index, body, false, center.x, center.y, center.z, axes, surface)
                : radius > 0 ? ColliderTarget.capsule(index, body, false, center.x, center.y, center.z, axes[3], axes[4], axes[5], extent.y, radius)
                : ColliderTarget.box(index, body, false, center.x, center.y, center.z, axes, extent.x, extent.y, extent.z);
        return target.framed(axes).moving(velocity.x / 20, velocity.y / 20, velocity.z / 20);
    }

    /** How far the box around it is from a place. */
    double away(Vector3d place) {
        var p = turn.transformInverse(new Vector3f((float) (place.x - center.x), (float) (place.y - center.y), (float) (place.z - center.z)));
        return p.absolute().sub(extent).sub(radius, radius, radius).max(new Vector3f()).length();
    }
}
