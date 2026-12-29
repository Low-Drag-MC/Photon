package com.lowdragmc.photon.client.vfx.box;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.Std140Layout;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.runtime.VFXPose;
import com.lowdragmc.photon.client.vfx.runtime.VFXScheduler;
import java.nio.ByteBuffer;
import net.minecraft.client.Camera;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * Where the cubic cells are that something is simulated in. The box of a local system is part of the effect. In world
 * space it lies along the world's axes and follows the effect by whole cells, so that what is in it stays where it is.
 */
public final class VFXBox {
    private final VFXSpace space;
    private final boolean ahead;
    public final int width, height, depth;
    /** The length of the edge of one cell. */
    public final float cell;
    /** The world position of its first corner; of a local one, from the effect. */
    private final Vector3d corner = new Vector3d();
    private final long[] cornerCell = new long[3];

    public VFXBox(VFXSpace space, int width, int height, int depth, float cell) {
        this(space, false, width, height, depth, cell);
    }

    /** @param ahead whether the way to the center of one along the world's axes turns with the effect all the same */
    public VFXBox(VFXSpace space, boolean ahead, int width, int height, int depth, float cell) {
        this.space = space;
        this.ahead = ahead;
        this.width = width;
        this.height = height;
        this.depth = depth;
        this.cell = cell;
    }

    /** What the uniform block of everything that works in one begins with; see {@link #write}. */
    public static Std140Layout layout() {
        return new Std140Layout()
                .add("ps_toWorld", GlslType.MAT4)
                .add("ps_fromWorld", GlslType.MAT4)
                .add("ps_corner", GlslType.VEC3)
                .add("ps_cell", GlslType.FLOAT)
                .add("ps_size", GlslType.VEC3);
    }

    public void write(Std140Layout layout, ByteBuffer buffer, int base, VFXPose pose) {
        var toWorld = axes(pose);
        layout.put(buffer, base, "ps_toWorld", toWorld.get(new float[16]));
        layout.put(buffer, base, "ps_fromWorld", toWorld.invert(new Matrix4f()).get(new float[16]));
        var from = space == VFXSpace.LOCAL ? new Vector3d() : pose.origin();
        layout.put(buffer, base, "ps_corner", (float) (corner.x - from.x), (float) (corner.y - from.y), (float) (corner.z - from.z));
        layout.put(buffer, base, "ps_cell", cell);
        layout.put(buffer, base, "ps_size", width, height, depth);
    }

    public long cellCount() {
        return (long) width * height * depth;
    }

    /** The first corner, see there; not to be changed. */
    public Vector3d corner() {
        return corner;
    }

    /** From the space it is in to the world's axes. */
    public Matrix4f axes(VFXPose pose) {
        return space == VFXSpace.LOCAL ? pose.localToWorld() : new Matrix4f();
    }

    /**
     * Has it come along; by how many cells. Null when that is so far that nothing in it can stay.
     *
     * @param center from the effect
     */
    @Nullable
    public Vector3f place(VFXPose pose, Vector3f center) {
        if (space == VFXSpace.LOCAL) {
            corner.set(center.x - width * cell / 2, center.y - height * cell / 2, center.z - depth * cell / 2);
            return new Vector3f();
        }
        var at = ahead ? pose.localToWorld().transformPosition(center, new Vector3f()) : pose.localToWorld().getTranslation(new Vector3f()).add(center);
        double[] middle = {pose.origin().x + at.x, pose.origin().y + at.y, pose.origin().z + at.z};
        int[] sizes = {width, height, depth};
        var shift = new Vector3f();
        boolean stays = true;
        for (int i = 0; i < 3; i++) {
            long now = (long) Math.floor(middle[i] / cell - sizes[i] / 2.0 + 0.5);
            long moved = now - cornerCell[i];
            cornerCell[i] = now;
            corner.setComponent(i, now * (double) cell);
            stays &= Math.abs(moved) < sizes[i];
            shift.setComponent(i, moved);
        }
        return stays ? shift : null;
    }

    /** Around all of its cells, for an effect that is at {@code now}. */
    public AABB whole(VFXPose now) {
        return around(new Vector3f(), new Vector3f(width, height, depth), now);
    }

    /** Around those between two corners counted in cells. */
    public AABB around(Vector3f low, Vector3f high, VFXPose now) {
        var matrix = (space == VFXSpace.LOCAL ? new Matrix4f(now.localToWorld()).translate((float) corner.x, (float) corner.y, (float) corner.z)
                : new Matrix4f()).scale(cell);
        var from = new Vector3f();
        var to = new Vector3f();
        matrix.transformAab(low, high, from, to);
        var origin = space == VFXSpace.LOCAL ? now.origin() : corner;
        return new AABB(from.x, from.y, from.z, to.x, to.y, to.z).move(origin.x, origin.y, origin.z);
    }

    /** From places counted in cells to the world's axes, from {@code origin} on, for an effect that is at {@code localToWorld} there. */
    public Matrix4f toWorld(Matrix4f localToWorld, Vector3d origin) {
        if (space == VFXSpace.LOCAL) return new Matrix4f(localToWorld).translate((float) corner.x, (float) corner.y, (float) corner.z).scale(cell);
        return new Matrix4f().translation((float) (corner.x - origin.x), (float) (corner.y - origin.y), (float) (corner.z - origin.z)).scale(cell);
    }

    /** The same for velocities. */
    public Matrix4f velocityToWorld(Matrix4f localToWorld) {
        return space == VFXSpace.LOCAL ? localToWorld : new Matrix4f();
    }

    /** From places counted in cells to coordinates counted from the camera, for an effect shown at {@code pose}. */
    public Matrix4f toCamera(VFXPose pose, Camera camera) {
        if (space == VFXSpace.LOCAL) {
            return VFXScheduler.toCamera(space, pose, camera).translate((float) corner.x, (float) corner.y, (float) corner.z).scale(cell);
        }
        var eye = camera.getPosition();
        return new Matrix4f().translation((float) (corner.x - eye.x), (float) (corner.y - eye.y), (float) (corner.z - eye.z)).scale(cell);
    }

    /** Which way {@code way} points once turned by {@code matrix}. */
    public static Vector3f direction(Matrix4f matrix, Vector3f way) {
        var turned = matrix.transformDirection(way);
        return turned.lengthSquared() > 1e-12f ? turned.normalize() : turned.set(0, 1, 0);
    }
}
