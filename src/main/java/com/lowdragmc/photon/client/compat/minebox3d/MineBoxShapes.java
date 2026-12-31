package com.lowdragmc.photon.client.compat.minebox3d;

import com.lowdragmc.minebox3d.mc.LevelPhysics;
import com.lowdragmc.minebox3d.mc.entity.EntityProxies;
import com.lowdragmc.minebox3d.physics.Body;
import com.lowdragmc.minebox3d.physics.Geometry;
import com.lowdragmc.minebox3d.physics.HeightFieldData;
import com.lowdragmc.minebox3d.physics.MeshData;
import com.lowdragmc.minebox3d.physics.Overlaps;
import com.lowdragmc.minebox3d.physics.QueryFilter;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.collision.CollisionScene;
import com.lowdragmc.photon.client.collision.FieldSurface;
import com.lowdragmc.photon.client.collision.HullSurface;
import com.lowdragmc.photon.client.collision.Surface;
import com.lowdragmc.photon.client.physics.RigidShape;
import com.lowdragmc.photon.client.vfx.data.volume.DistanceBaker;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import net.minecraft.Util;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

/** The only class that knows MineBox3D, to be touched only when that is there. */
public final class MineBoxShapes {
    /** Places in a field for each block of a mesh. */
    private static final int FINENESS = 16;
    private static final int LEAST_PLACES = 48;
    private static final int MOST_PLACES = 128;
    /** A height field with more points along an edge leaves some of them out. */
    private static final int MOST_POINTS = 256;

    private static final Overlaps FOUND = new Overlaps(64);
    private static final Map<float[], HullSurface> HULLS = new WeakHashMap<>();
    /** By the data and its scale; null in it while it is still being worked out, or if that failed. */
    private static final Map<Object, Map<Vector3f, CompletableFuture<FieldSurface>>> FIELDS = new WeakHashMap<>();

    private MineBoxShapes() {
    }

    public static void collect(Level level, AABB room, float ahead, List<RigidShape> shapes) {
        var physics = LevelPhysics.existing(level);
        if (physics == null || !physics.world().isOpen()) return;
        try (var use = physics.world().use()) {
            physics.world().overlapAABB(room.minX, room.minY, room.minZ, room.maxX, room.maxY, room.maxZ, QueryFilter.ALL, FOUND);
            var poses = new HashMap<Body, Pose>();
            for (int i = 0; i < FOUND.count(); i++) {
                var shape = FOUND.shape(i);
                if (shape == null || shape.isSensor()) continue;
                var body = shape.body();
                var pose = poses.computeIfAbsent(body, any -> EntityProxies.entityOf(body) == null ? Pose.of(body, ahead) : Pose.NONE);
                if (pose == Pose.NONE) continue;
                var made = pose.place(shape.id(), body, shape.geometry());
                if (made != null) shapes.add(made);
            }
        } catch (WrongThreadException e) {
            // another thread is just stepping it
        }
    }

    /** Where a body is, and how it moves: by what it is drawn between, which is also true of those that are only put somewhere. */
    private record Pose(Vector3d position, Quaternionf turn, Vector3f velocity, Vector3f spin) {
        private static final Pose NONE = new Pose(new Vector3d(), new Quaternionf(), new Vector3f(), new Vector3f());

        private static Pose of(Body body, float ahead) {
            var velocity = new Vector3f().set(body.renderPosition(1, new Vector3d()).sub(body.renderPosition(0, new Vector3d())));
            if (velocity.length() > CollisionScene.MAX_TARGET_MOTION) velocity.zero();
            velocity.mul(20);
            var turned = body.renderRotation(1, new Quaternionf()).mul(body.renderRotation(0, new Quaternionf()).conjugate());
            if (turned.w < 0) turned.mul(-1);
            var spin = new Vector3f(turned.x, turned.y, turned.z);
            float sin = spin.length();
            if (sin > 1e-6f) spin.mul(2 * (float) Math.atan2(sin, turned.w) * 20 / sin);
            else spin.zero();
            return new Pose(body.renderPosition(ahead, new Vector3d()), body.renderRotation(ahead, new Quaternionf()), velocity, spin);
        }

        @Nullable
        private RigidShape place(long id, Body body, Geometry geometry) {
            return switch (geometry) {
                case Geometry.Sphere s -> place(id, body, new Vector3f(s.cx(), s.cy(), s.cz()), new Quaternionf(), new Vector3f(), s.radius(), null);
                case Geometry.Capsule c -> {
                    var a = new Vector3f(c.ax(), c.ay(), c.az());
                    var b = new Vector3f(c.bx(), c.by(), c.bz());
                    var way = b.sub(a, new Vector3f());
                    float reach = way.length() / 2;
                    yield place(id, body, a.add(b, new Vector3f()).mul(0.5f), reach > 1e-6f ? new Quaternionf().rotationTo(new Vector3f(0, 1, 0), way) : new Quaternionf(),
                            new Vector3f(0, reach, 0), c.radius(), null);
                }
                case Geometry.Box b -> place(id, body, new Vector3f(b.cx(), b.cy(), b.cz()), new Quaternionf(b.qx(), b.qy(), b.qz(), b.qw()), new Vector3f(b.hx(), b.hy(), b.hz()), 0, null);
                case Geometry.Hull h -> place(id, body, HULLS.computeIfAbsent(h.points(), HullSurface::of));
                case Geometry.Mesh m -> place(id, body, field(m.data(), new Vector3f(m.sx(), m.sy(), m.sz()), () -> corners(m.data(), m.sx(), m.sy(), m.sz())));
                case Geometry.HeightField f -> place(id, body, field(f.data(), new Vector3f(1), () -> corners(f.data())));
            };
        }

        @Nullable
        private RigidShape place(long id, Body body, @Nullable Surface surface) {
            return surface == null ? null : place(id, body, surface.middle(), new Quaternionf(), surface.half(), 0, surface);
        }

        private RigidShape place(long id, Body body, Vector3f middle, Quaternionf own, Vector3f extent, float radius, @Nullable Surface surface) {
            var arm = turn.transform(middle, new Vector3f());
            return new RigidShape(id, body, new Vector3d(position).add(arm), turn.mul(own, new Quaternionf()), extent, radius, surface,
                    spin.cross(arm, new Vector3f()).add(velocity), spin);
        }
    }

    @Nullable
    private static FieldSurface field(Object data, Vector3f scale, Supplier<float[]> triangles) {
        return FIELDS.computeIfAbsent(data, any -> new HashMap<>())
                .computeIfAbsent(scale, any -> CompletableFuture.supplyAsync(() -> bake(triangles.get()), Util.backgroundExecutor())).getNow(null);
    }

    @Nullable
    private static FieldSurface bake(float[] corners) {
        if (corners.length == 0) return null;
        try {
            var min = new Vector3f(Float.POSITIVE_INFINITY);
            var max = new Vector3f(Float.NEGATIVE_INFINITY);
            for (int i = 0; i < corners.length; i++) {
                min.setComponent(i % 3, Math.min(min.get(i % 3), corners[i]));
                max.setComponent(i % 3, Math.max(max.get(i % 3), corners[i]));
            }
            var size = max.sub(min);
            return new FieldSurface(DistanceBaker.bakeSolid(corners, Mth.clamp((int) Math.min(size.get(size.maxComponent()) * FINENESS, MOST_PLACES), LEAST_PLACES, MOST_PLACES)));
        } catch (RuntimeException | OutOfMemoryError e) {
            Photon.LOGGER.warn("Effects go without a mesh of MineBox3D", e);
            return null;
        }
    }

    private static float[] corners(MeshData data, float sx, float sy, float sz) {
        var vertices = data.vertices();
        var indices = data.indices();
        // mirrored, it would be inside out
        boolean turned = sx * sy * sz < 0;
        var corners = new float[indices.length * 3];
        for (int i = 0; i < indices.length; i++) {
            int from = indices[turned ? i / 3 * 3 + 2 - i % 3 : i] * 3;
            corners[i * 3] = vertices[from] * sx;
            corners[i * 3 + 1] = vertices[from + 1] * sy;
            corners[i * 3 + 2] = vertices[from + 2] * sz;
        }
        return corners;
    }

    /** Cells that were left out of it are there: it does not say which. */
    private static float[] corners(HeightFieldData data) {
        var heights = data.heights();
        int countX = data.countX(), countZ = data.countZ();
        int every = Math.max(1, Mth.positiveCeilDiv(Math.max(countX, countZ) - 1, MOST_POINTS));
        int width = Mth.positiveCeilDiv(countX - 1, every), depth = Mth.positiveCeilDiv(countZ - 1, every);
        var corners = new float[width * depth * 18];
        int at = 0;
        for (int z = 0; z < depth; z++) {
            for (int x = 0; x < width; x++) {
                // both of its triangles, seen from above
                for (int corner : new int[]{0, 2, 1, 1, 2, 3}) {
                    int px = Math.min((x + (corner & 1)) * every, countX - 1), pz = Math.min((z + (corner >> 1)) * every, countZ - 1);
                    corners[at++] = px * data.scaleX();
                    corners[at++] = heights[pz * countX + px] * data.scaleY();
                    corners[at++] = pz * data.scaleZ();
                }
            }
        }
        return corners;
    }
}
