package com.lowdragmc.photon.uitest;

import com.lowdragmc.minebox3d.client.PhysicsDebugRenderer;
import com.lowdragmc.minebox3d.mc.LevelPhysics;
import com.lowdragmc.minebox3d.physics.Body;
import com.lowdragmc.minebox3d.physics.BodyDef;
import com.lowdragmc.minebox3d.physics.BodyType;
import com.lowdragmc.minebox3d.physics.Geometry;
import com.lowdragmc.minebox3d.physics.HeightFieldData;
import com.lowdragmc.minebox3d.physics.MeshData;
import com.lowdragmc.minebox3d.physics.PhysicsWorld;
import com.lowdragmc.minebox3d.physics.QueryFilter;
import com.lowdragmc.minebox3d.physics.ShapeDef;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

/** Bodies in the client's own physics, for {@link VfxRigidBodiesScenario}; only loaded where MineBox3D is. */
final class VfxRigidSite {
    enum Kind {
        BALL, CAPSULE, BOX, HULL, MESH, MIRRORED_MESH, GROUND
    }

    record Hit(double away, Vector3f normal) {
    }

    private final PhysicsWorld world;
    private final Vector3d origin;
    private final List<Body> bodies = new ArrayList<>();
    private final List<AutoCloseable> data = new ArrayList<>();

    VfxRigidSite(Level level, Vector3d origin) {
        world = Objects.requireNonNull(LevelPhysics.of(level), "the natives of MineBox3D").world();
        this.origin = origin;
    }

    static float[] gem(int corners, float radius, long seed) {
        var random = new Random(seed);
        var points = new float[corners * 3];
        for (int i = 0; i < corners; i++) {
            var at = new Vector3f((float) random.nextGaussian(), (float) random.nextGaussian(), (float) random.nextGaussian()).normalize(radius);
            for (int axis = 0; axis < 3; axis++) points[i * 3 + axis] = at.get(axis) + 0.2f;
        }
        return points;
    }

    /** An L of two boxes, one edge on the middle of the body. */
    private MeshData corner() {
        float[][] boxes = {{0, 0, 0, 2, 0.5f, 1}, {0, 0.5f, 0, 0.5f, 2, 1}};
        int[] order = {0, 2, 3, 0, 3, 1, 4, 5, 7, 4, 7, 6, 0, 1, 5, 0, 5, 4, 2, 6, 7, 2, 7, 3, 0, 4, 6, 0, 6, 2, 1, 3, 7, 1, 7, 5};
        var vertices = new float[48];
        var indices = new int[72];
        for (int box = 0; box < 2; box++) {
            for (int i = 0; i < 24; i++) vertices[box * 24 + i] = boxes[box][i % 3 + ((i / 3 >> i % 3 & 1) != 0 ? 3 : 0)];
            for (int i = 0; i < 36; i++) indices[box * 36 + i] = order[i] + box * 8;
        }
        var mesh = MeshData.create(vertices, indices, true);
        data.add(mesh);
        return mesh;
    }

    private HeightFieldData hills() {
        var heights = new float[17 * 17];
        for (int i = 0; i < heights.length; i++) heights[i] = (float) (Math.sin(i % 17 * 0.5) * Math.cos(i / 17 * 0.4)) * 0.4f;
        var field = HeightFieldData.create(heights, 17, 17, null, 0.25f, 1, 0.25f, -1, 1);
        data.add(field);
        return field;
    }

    private Body add(BodyType type, double x, double y, double z, Quaternionf turn, Geometry geometry, ShapeDef def) {
        var body = world.createBody(new BodyDef().type(type).position(origin.x + x, origin.y + y, origin.z + z).rotation(turn).name("photon:test"));
        body.createShape(def, geometry);
        bodies.add(body);
        return body;
    }

    void add(Kind kind, double x, double y, double z) {
        var turn = kind == Kind.GROUND ? new Quaternionf() : new Quaternionf().rotationYXZ(0.5f, 0.2f, 0.4f);
        add(BodyType.STATIC, x, y, z, turn, switch (kind) {
            case BALL -> new Geometry.Sphere(0.3f, 0.1f, -0.2f, 1);
            case CAPSULE -> new Geometry.Capsule(-1, 0.2f, 0, 1, 0.5f, 0.3f, 0.5f);
            case BOX -> new Geometry.Box(1, 0.4f, 1.3f, 0.2f, 0.3f, 0, 0, (float) Math.sin(0.3), 0, (float) Math.cos(0.3));
            case HULL -> Geometry.Hull.of(gem(24, 1.2f, 4));
            case MESH -> Geometry.Mesh.of(corner());
            case MIRRORED_MESH -> new Geometry.Mesh(corner(), -0.8f, 1.2f, 1);
            case GROUND -> new Geometry.HeightField(hills());
        }, new ShapeDef());
    }

    void sensor(double x, double y, double z) {
        add(BodyType.STATIC, x, y, z, new Quaternionf(), Geometry.Box.of(1, 1, 1), new ShapeDef().sensor(true));
    }

    void still(double x, double y, double z, boolean hull) {
        add(BodyType.STATIC, x, y, z, new Quaternionf().rotationXYZ((float) x, (float) y, 0), hull ? Geometry.Hull.of(gem(16, 0.6f, (long) (x * 1000))) : Geometry.Box.of(0.4f, 0.6f, 0.3f),
                new ShapeDef());
    }

    /** So many of one mesh, up and down. */
    void meshes(int count) {
        var mesh = corner();
        for (int i = 0; i < count; i++) add(BodyType.STATIC, i % 8 * 2 - 8, i / 32 * 3 - 3, i / 8 % 4 * 3 - 6, new Quaternionf().rotationXYZ(i, i * 2, 0), Geometry.Mesh.of(mesh), new ShapeDef());
    }

    /** To the side and up, and around itself. */
    void spinning(double x, double y, double z) {
        var body = add(BodyType.KINEMATIC, x, y, z, new Quaternionf(), Geometry.Box.of(1, 0.5f, 1), new ShapeDef());
        body.setLinearVelocity(2, 1, 0);
        body.setAngularVelocity(0, 3, 0);
    }

    /** A floor half a block below, and all kinds of things that fall on it. */
    void heap(int count) {
        add(BodyType.STATIC, 0, -0.5, 0, new Quaternionf(), Geometry.Box.of(8, 0.5f, 8), new ShapeDef());
        for (int i = 0; i < count; i++) {
            var turn = new Quaternionf().rotationXYZ(i, i * 2, 0);
            add(BodyType.DYNAMIC, i % 3 - 1, 1.5 + i * 0.7, i / 3 % 3 - 1, turn, switch (i % 4) {
                case 0 -> Geometry.Box.of(0.7f, 0.4f, 0.5f);
                case 1 -> Geometry.Hull.of(gem(20, 0.7f, i));
                case 2 -> new Geometry.Sphere(0, 0, 0, 0.6f);
                default -> new Geometry.Capsule(0, -0.5f, 0, 0, 0.5f, 0, 0.35f);
            }, new ShapeDef());
        }
        add(BodyType.STATIC, 3, 0, -1, new Quaternionf(), Geometry.Mesh.of(corner()), new ShapeDef());
    }

    /** Lines around all of them, for as long as it is on. */
    static void outline(boolean on) {
        if (PhysicsDebugRenderer.isEnabled() != on) PhysicsDebugRenderer.toggle();
    }

    /** What Box3D itself says a ray meets first; null for nothing. */
    @Nullable
    Hit ray(Vector3f from, Vector3f way) {
        var hit = world.castRayClosest(origin.x + from.x, origin.y + from.y, origin.z + from.z, way.x, way.y, way.z, QueryFilter.ALL);
        return hit == null ? null : new Hit(hit.fraction() * way.length(), new Vector3f(hit.normalX(), hit.normalY(), hit.normalZ()));
    }

    void clear() {
        for (var body : bodies) if (body.isValid()) body.destroy();
        bodies.clear();
        for (var each : data) {
            try {
                each.close();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }
        data.clear();
    }
}
