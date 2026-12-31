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
import org.joml.Matrix3d;
import org.joml.Matrix4d;
import org.joml.Matrix4f;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * Where the cubic cells are that something is simulated in. The box of a local system is part of the effect. In world
 * space it follows the effect by whole cells, so that what is in it stays where it is, and lies along the world's axes
 * wherever that covers the same place as one turned like the effect.
 */
public final class VFXBox {
    /** How much shorter than asked for it may be along an axis for lying differently. */
    private static final double SLACK = 0.1;

    private final VFXSpace space;
    private final boolean upright, closed;
    public final int width, height, depth;
    /** The length of the edge of one cell. */
    public final float cell;
    /** From its axes to those of its space. */
    private Matrix3d turn = new Matrix3d();
    /** Its first corner along its own axes, from the origin of the world; of a local one, from the effect. */
    private final Vector3d corner = new Vector3d();
    private final long[] cornerCell = new long[3];
    /** Where its corner has been first, from where on it goes by whole cells. Null for one that has those the world's blocks are in line with. */
    @Nullable
    private Vector3d first;
    private boolean placed;

    public VFXBox(VFXSpace space, BoxSettings settings, int width, int height, int depth, float cell) {
        this(space, settings.upright(), settings.walls(), width, height, depth, cell);
    }

    private VFXBox(VFXSpace space, boolean upright, boolean closed, int width, int height, int depth, float cell) {
        this.space = space;
        this.upright = upright;
        this.closed = closed;
        this.width = width;
        this.height = height;
        this.depth = depth;
        this.cell = cell;
    }

    /** Where it is by now, for later. */
    public VFXBox copy() {
        var copy = new VFXBox(space, upright, closed, width, height, depth, cell);
        copy.turn = turn;
        copy.corner.set(corner);
        return copy;
    }

    public boolean isAsLarge(VFXBox other) {
        return width == other.width && height == other.height && depth == other.depth && cell == other.cell;
    }

    /** Has it lie like {@code other}, which it takes the place of. */
    public void lieLike(VFXBox other) {
        turn = other.turn;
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
        var from = space == VFXSpace.LOCAL ? new Vector3d() : turn.transformTranspose(pose.origin(), new Vector3d());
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

    /** From its axes to the world's, and for a local one from places in the effect. */
    public Matrix4f axes(VFXPose pose) {
        return velocityToWorld(pose.localToWorld());
    }

    /**
     * Has it lie like the effect. What is in it stays in the world, so while there is something it only turns once it
     * would not cover the place any more that it is for.
     *
     * @param empty whether it begins anew
     * @return whether it lies differently now
     */
    public boolean turn(VFXPose pose, boolean empty) {
        placed &= !empty;
        if (space == VFXSpace.LOCAL) return false;
        var wanted = new Matrix3d().set(turned(pose.localToWorld(), upright));
        if (!empty && covers(turn, wanted, SLACK)) return false;
        var along = alongAxes(wanted);
        var next = covers(along, wanted, empty && closed ? 1e-3 : SLACK) ? along : wanted;
        boolean other = !next.equals(turn, 1e-9);
        turn = next;
        placed &= !other;
        return other;
    }

    /** @param upright whether about the vertical alone */
    public static Quaterniond turned(Matrix4f localToWorld, boolean upright) {
        var matrix = new Matrix4f(localToWorld);
        // a mirrored one is no turned one, but covers the same
        if (matrix.determinant3x3() < 0) matrix.scale(1, 1, -1);
        var turned = matrix.getUnnormalizedRotation(new Quaternionf()).get(new Quaterniond());
        if (upright) turned.set(0, turned.y, 0, turned.w);
        double length = turned.lengthSquared();
        return length > 1e-6 && length < 2 ? turned.normalize() : turned.identity();
    }

    /** Whether it lies as good as {@code wanted} does with {@code turn}. What has no walls keeps out of the corners. */
    private boolean covers(Matrix3d turn, Matrix3d wanted, double slack) {
        var between = turn.transpose(new Matrix3d()).mul(wanted);
        double[] size = {width, height, depth};
        for (int row = 0; row < 3; row++) {
            double reach = 0;
            for (int column = 0; column < 3; column++) {
                double part = Math.abs(between.get(column, row)) * size[column];
                reach += closed ? part : part * part;
            }
            if ((closed ? reach : Math.sqrt(reach)) > size[row] * (1 + slack)) return false;
        }
        return true;
    }

    /** The way to lie along the axes that is closest to {@code turn}. */
    private static Matrix3d alongAxes(Matrix3d turn) {
        var x = longest(turn.getColumn(0, new Vector3d()));
        var y = turn.getColumn(1, new Vector3d());
        y = longest(y.sub(x.mul(x.dot(y), new Vector3d())));
        return new Matrix3d(x, y, x.cross(y, new Vector3d()));
    }

    private static Vector3d longest(Vector3d way) {
        int axis = way.maxComponent();
        double sign = Math.signum(way.get(axis));
        return new Vector3d().setComponent(axis, sign);
    }

    /**
     * Has it come along; by how many cells. Null when that is so far that nothing in it can stay. Means nothing when it
     * is empty or has {@link #turn turned}.
     *
     * @param center from the effect
     */
    @Nullable
    public Vector3f place(VFXPose pose, Vector3f center) {
        var at = new Vector3d(center);
        if (space == VFXSpace.WORLD) {
            var matrix = pose.localToWorld();
            if (upright) turned(matrix, true).transform(at);
            else at.set(matrix.transformDirection(center, new Vector3f()));
            turn.transformTranspose(at.add(matrix.m30(), matrix.m31(), matrix.m32()).add(pose.origin()));
        }
        at.sub(new Vector3d(width, height, depth).mul(cell / 2.0));
        if (!placed) first = space == VFXSpace.WORLD && turn.equals(alongAxes(turn), 0) ? null : new Vector3d(at);
        placed = true;
        if (first != null) at.sub(first);
        var shift = new Vector3f();
        boolean stays = true;
        int[] sizes = {width, height, depth};
        for (int i = 0; i < 3; i++) {
            long now = (long) Math.floor(at.get(i) / cell + 0.5);
            long moved = now - cornerCell[i];
            cornerCell[i] = now;
            corner.setComponent(i, now * (double) cell);
            stays &= Math.abs(moved) < sizes[i];
            shift.setComponent(i, moved);
        }
        if (first != null) corner.add(first);
        return stays ? shift : null;
    }

    /** Places counted in its cells, counted in those of {@code other}, which is in the same space. */
    public Matrix4f into(VFXBox other) {
        var between = other.turn.transpose(new Matrix3d()).mul(turn);
        var from = between.transform(corner, new Vector3d()).sub(other.corner).div(other.cell);
        return floats(between.scale((double) cell / other.cell)).setTranslation((float) from.x, (float) from.y, (float) from.z);
    }

    /** Around all of its cells, for an effect that is at {@code now}. */
    public AABB whole(VFXPose now) {
        return around(new Vector3f(), new Vector3f(width, height, depth), now);
    }

    /** Around those between two corners counted in cells. */
    public AABB around(Vector3f low, Vector3f high, VFXPose now) {
        var origin = space == VFXSpace.LOCAL ? now.origin() : turn.transform(corner, new Vector3d());
        var from = new Vector3f();
        var to = new Vector3f();
        toWorld(now.localToWorld(), origin).transformAab(low, high, from, to);
        return new AABB(from.x, from.y, from.z, to.x, to.y, to.z).move(origin.x, origin.y, origin.z);
    }

    /** From places counted in cells to the world's axes, from {@code origin} on, for an effect that is at {@code localToWorld} there. */
    public Matrix4f toWorld(Matrix4f localToWorld, Vector3d origin) {
        if (space == VFXSpace.LOCAL) return new Matrix4f(localToWorld).translate((float) corner.x, (float) corner.y, (float) corner.z).scale(cell);
        var from = turn.transform(corner, new Vector3d()).sub(origin);
        return floats(turn).setTranslation((float) from.x, (float) from.y, (float) from.z).scale(cell);
    }

    /** The same for velocities. */
    public Matrix4f velocityToWorld(Matrix4f localToWorld) {
        return space == VFXSpace.LOCAL ? localToWorld : floats(turn);
    }

    private static Matrix4f floats(Matrix3d matrix) {
        return new Matrix4f(new Matrix4d(matrix));
    }

    /** From places counted in cells to coordinates counted from the camera, for an effect shown at {@code pose}. */
    public Matrix4f toCamera(VFXPose pose, Camera camera) {
        if (space == VFXSpace.LOCAL) {
            return VFXScheduler.toCamera(space, pose, camera.getPosition()).translate((float) corner.x, (float) corner.y, (float) corner.z).scale(cell);
        }
        var eye = camera.getPosition();
        return toWorld(pose.localToWorld(), new Vector3d(eye.x, eye.y, eye.z));
    }

    /** Which way {@code way} points once turned by {@code matrix}. */
    public static Vector3f direction(Matrix4f matrix, Vector3f way) {
        var turned = matrix.transformDirection(way);
        return turned.lengthSquared() > 1e-12f ? turned.normalize() : turned.set(0, 1, 0);
    }
}
