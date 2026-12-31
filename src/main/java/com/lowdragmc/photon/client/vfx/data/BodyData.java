package com.lowdragmc.photon.client.vfx.data;

import com.lowdragmc.photon.client.collision.ColliderTarget;
import com.lowdragmc.photon.client.collision.CollisionScene;
import com.lowdragmc.photon.client.collision.HullSurface;
import com.lowdragmc.photon.client.collision.Surface;
import com.lowdragmc.photon.client.gameobject.collider.ColliderObject;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.physics.RigidBodies;
import com.lowdragmc.photon.client.physics.RigidShape;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * Solid things that move: the colliders of the effect, or the entities or rigid bodies around it. {@code vfx/sweep.glsl}
 * says what they are to a kernel; with {@link #name()} {@code entities} it finds them in
 * {@code pd_entities[pd_entitiesCount]}, and asks {@code pd_entitiesDistance} and the like about them by their number,
 * as only those know the surface of every shape.
 *
 * @param range how far from the effect they are looked for, in blocks
 * @param mine  whether the entity the effect belongs to is one of them
 * @param order what entities are sorted by
 * @param parts what of each entity
 */
public record BodyData(Source source, float range, boolean mine, Order order, Parts parts) implements VFXData {
    public static final BodyData COLLIDERS = new BodyData(Source.COLLIDERS, 0, false);
    /** Of each kind at once. */
    public static final int MOST = 64;
    private static final int HEADER = 16;
    private static final int BYTES = 96;
    /** Of all the surfaces that are no simple shapes together. */
    private static final int MOST_SURFACE_BYTES = 64 << 20;

    public enum Source {
        COLLIDERS, ENTITIES, LIVING, MOBS, PLAYERS,
        /** There are some only with MineBox3D, see {@link RigidBodies}. */
        RIGID_BODIES
    }

    public enum Order {
        ANY,
        /** By how far from the effect they are. */
        NEAREST,
        /** Each is the closest to the one before it that is left. */
        CHAIN
    }

    /** Those of an entity come one after the other, in the order of {@link EntityLimbs.Kind}. */
    public enum Parts {
        /** The box the game has around it. */
        WHOLE,
        /** The one around it for those that are drawn with no boxes, or for which there is no room. */
        LIMBS,
        HEAD, HANDS, FEET, HANDS_AND_FEET;

        private boolean has(EntityLimbs.Kind kind) {
            return switch (kind) {
                case HEAD -> this == HEAD || this == LIMBS;
                case RIGHT_HAND, LEFT_HAND -> this == HANDS || this == HANDS_AND_FEET || this == LIMBS;
                case RIGHT_FOOT, LEFT_FOOT -> this == FEET || this == HANDS_AND_FEET || this == LIMBS;
                case OTHER -> this == LIMBS;
            };
        }
    }

    public BodyData(Source source, float range, boolean mine) {
        this(source, range, mine, Order.ANY, Parts.WHOLE);
    }

    public BodyData inOrder(Order order) {
        return new BodyData(source, range, mine, order, parts);
    }

    public BodyData within(float range) {
        return new BodyData(source, range, mine, order, parts);
    }

    public BodyData of(Parts parts) {
        return new BodyData(source, range, mine, order, parts);
    }

    private record Body(Vector3f center, int shape, Quaternionf turn, Vector3f extent, float radius, Vector3f velocity, int kind, Vector3f spin, Vector3f end, int first, int count) {
        private Body(Vector3f center, int shape, Quaternionf turn, Vector3f extent, float radius, Vector3f velocity, int kind) {
            this(center, shape, turn, extent, radius, velocity, kind, new Vector3f(), center, 0, 0);
        }
    }

    private static final class Bodies implements AutoCloseable {
        private static final long SURFACES = HEADER + MOST * (long) BYTES;

        private GpuBuffer buffer = create(SURFACES);
        /** Where in the buffer the surfaces are that are there, in words from the first. */
        private final Map<Surface, Integer> places = new IdentityHashMap<>();
        private Set<Surface> asked = Set.of();

        private static GpuBuffer create(long size) {
            return Objects.requireNonNull(GpuDevice.get()).createBuffer("vfx bodies", size);
        }

        /** Null for one that there is no room for. */
        @Nullable
        private Integer placeOf(Surface surface) {
            return places.get(surface);
        }

        private void hold(List<Surface> wanted, CommandList commands) {
            var all = new HashSet<>(wanted);
            if (places.keySet().containsAll(all) || all.equals(asked)) return;
            asked = all;
            places.clear();
            int size = 0;
            for (var surface : wanted) {
                if (places.containsKey(surface) || size + surface.bytes() > MOST_SURFACE_BYTES) continue;
                places.put(surface, size / 4);
                size += surface.bytes();
            }
            var data = ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder());
            places.forEach((surface, place) -> surface.write(data.position(place * 4)));
            if (SURFACES + size > buffer.size()) {
                commands.closeAfter(buffer);
                buffer = create(SURFACES + Math.min(MOST_SURFACE_BYTES, size * 2L));
            }
            if (size > 0) commands.upload(buffer.slice(SURFACES, size), data.rewind());
        }

        @Override
        public void close() {
            buffer.close();
        }
    }

    /** Two of different settings can be in one kernel. */
    public String name() {
        return switch (source) {
            case COLLIDERS -> "colliders";
            case RIGID_BODIES -> "rigid" + Integer.toUnsignedString(hashCode(), 36);
            default -> "entities" + Integer.toUnsignedString(hashCode(), 36);
        };
    }

    @Override
    public int hashCode() {
        return (((source.name().hashCode() * 31 + Float.hashCode(range)) * 31 + Boolean.hashCode(mine)) * 31 + order.name().hashCode()) * 31 + parts.name().hashCode();
    }

    @Override
    public int storages() {
        return 1;
    }

    @Override
    public int preparations() {
        return 1;
    }

    @Override
    public String declare(Slots slots) {
        return ("#moj_import <photon:vfx/sweep.glsl>\n" + (source == Source.RIGID_BODIES ? SurfaceGlsl.BODIES : """
                layout(std430, binding = @binding) readonly buffer PD_@name { int pd_@nameCount; int pd_@nameUnused[3]; PD_Body pd_@name[]; };
                void pd_@nameMeet(int i, vec3 from, vec3 to, float radius, float dt, inout PD_Hit hit) { pd_sweepBody(pd_@name[i], from, to, radius, dt, hit); }
                float pd_@nameDistance(int i, vec3 point) { return pd_bodyDistance(pd_@name[i], point); }
                bool pd_@nameHolds(int i, vec3 point) { return pd_bodyDistance(pd_@name[i], point) < 0.0; }
                """) + """
                PD_Hit pd_@nameSweep(vec3 from, vec3 to, float radius, float dt) {
                    PD_Hit hit = PD_MISS;
                    for (int i = 0; i < pd_@nameCount; i++) pd_@nameMeet(i, from, to, radius, dt, hit);
                    return hit;
                }
                // the one whose surface is closest, or -1
                int pd_@nameNearest(vec3 point, out float distance) {
                    int nearest = -1;
                    distance = 1e9;
                    for (int i = 0; i < pd_@nameCount; i++) {
                        float d = pd_@nameDistance(i, point);
                        if (d < distance) {
                            distance = d;
                            nearest = i;
                        }
                    }
                    return nearest;
                }
                """).replace("@binding", "" + slots.storage()).replace("@name", name());
    }

    private Bodies of(VFXDataContext context) {
        return context.system().extra(this, Bodies::new);
    }

    @Override
    public void prepare(int round, VFXDataContext context, CommandList commands) {
        // colliders move with the frames; entities are where the last tick put them, and shown on their way there
        float ahead = context.scene() == null ? 1 : Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        var bodies = switch (source) {
            case COLLIDERS -> colliders(context);
            case RIGID_BODIES -> rigid(context, ahead, commands);
            default -> entities(context, ahead);
        };
        var data = ByteBuffer.allocateDirect(HEADER + bodies.size() * BYTES).order(ByteOrder.nativeOrder());
        data.putInt(bodies.size()).position(HEADER);
        for (var body : bodies) {
            put(data, body.center).putInt(body.shape);
            data.putFloat(body.turn.x).putFloat(body.turn.y).putFloat(body.turn.z).putFloat(body.turn.w);
            put(data, body.extent).putFloat(body.radius);
            put(data, body.velocity).putInt(body.kind);
            put(data, body.spin).putInt(body.first);
            put(data, body.end).putInt(body.count);
        }
        commands.upload(of(context).buffer.slice(0, data.capacity()), data.rewind());
    }

    private static ByteBuffer put(ByteBuffer data, Vector3f v) {
        return data.putFloat(v.x).putFloat(v.y).putFloat(v.z);
    }

    @Override
    public void bind(VFXDataContext context, CommandList commands, CommandList.DispatchBuilder kernel, Slots slots) {
        kernel.storage(slots.storage(), of(context).buffer.all(), GpuAccess.READ);
    }

    private static List<Body> colliders(VFXDataContext context) {
        var bodies = new ArrayList<Body>();
        for (var object : context.host().objects()) {
            if (!(object instanceof ColliderObject collider) || !collider.isActive() || collider.isRemoved()) continue;
            var target = collider.target();
            if (target != null && !target.trigger && bodies.size() < MOST) bodies.add(body(target, context.origin()));
        }
        return bodies;
    }

    private static Body body(ColliderTarget target, Vector3d origin) {
        var axes = target.axes;
        var up = new Vector3f((float) axes[3], (float) axes[4], (float) axes[5]);
        boolean box = target.shape == ColliderTarget.Shape.BOX;
        Quaternionf turn;
        if (box) {
            // the third axis points either way, which a box does not mind but a rotation does
            var side = new Vector3f((float) axes[0], (float) axes[1], (float) axes[2]);
            turn = new Quaternionf().setFromNormalized(new Matrix3f(side, up, side.cross(up, new Vector3f())));
        } else {
            turn = up.lengthSquared() > 0 ? new Quaternionf().rotationTo(new Vector3f(0, 1, 0), up) : new Quaternionf();
        }
        return new Body(new Vector3f((float) (target.cx - origin.x), (float) (target.cy - origin.y), (float) (target.cz - origin.z)),
                box ? 0 : target.shape == ColliderTarget.Shape.PLANE ? 2 : 1, turn,
                box ? new Vector3f((float) target.ex, (float) target.ey, (float) target.ez) : new Vector3f(0, (float) target.ex, 0),
                (float) target.radius, new Vector3f((float) target.mx, (float) target.my, (float) target.mz).mul(20), 0);
    }

    private static Body body(EntityLimbs.Limb limb, Vector3d origin, int entity) {
        var center = new Vector3f().set(limb.center().sub(origin, new Vector3d()));
        return new Body(center, 0, limb.turn(), limb.extent(), 0, limb.velocity(), entity, limb.spin(), limb.end().add(center, new Vector3f()), 0, 0);
    }

    private List<Body> rigid(VFXDataContext context, float ahead, CommandList commands) {
        var place = context.place();
        var shapes = RigidBodies.within(context.level(), new AABB(place.x, place.y, place.z, place.x, place.y, place.z).inflate(range), ahead);
        var held = of(context);
        held.hold(shapes.stream().map(RigidShape::surface).filter(Objects::nonNull).toList(), commands);
        var bodies = new ArrayList<Body>();
        for (var shape : shapes) {
            var surface = shape.surface();
            var first = surface == null ? Integer.valueOf(0) : held.placeOf(surface);
            if (first == null) continue;
            var center = new Vector3f().set(shape.center().sub(context.origin(), new Vector3d()));
            int kind = surface instanceof HullSurface ? 3 : surface != null ? 4 : shape.radius() > 0 ? 1 : 0;
            bodies.add(new Body(center, kind, shape.turn(), shape.extent(), shape.radius(), shape.velocity(), 0, shape.spin(), center, first,
                    surface instanceof HullSurface hull ? hull.sideCount() : 0));
        }
        return bodies;
    }

    private static Vector3f between(double x, double y, double z, double mx, double my, double mz, Vector3d origin, float ahead) {
        double back = 1 - ahead;
        return new Vector3f((float) (x - origin.x - mx * back), (float) (y - origin.y - my * back), (float) (z - origin.z - mz * back));
    }

    private static void chain(List<Entity> entities) {
        for (int i = 1; i < entities.size(); i++) {
            var last = entities.get(i - 1);
            int next = i;
            for (int j = i + 1; j < entities.size(); j++) {
                if (entities.get(j).distanceToSqr(last) < entities.get(next).distanceToSqr(last)) next = j;
            }
            Collections.swap(entities, i, next);
        }
    }

    private List<Body> entities(VFXDataContext context, float ahead) {
        var level = context.level();
        if (level == null) return List.of();
        var origin = context.origin();
        var owner = context.host().owner();
        var place = context.place();
        var around = new AABB(place.x, place.y, place.z, place.x, place.y, place.z).inflate(range);
        var found = level.getEntities((Entity) null, around, entity -> entity.isAlive() && !entity.isSpectator() && (mine || entity != owner)
                && switch (source) {
            case LIVING -> entity instanceof LivingEntity;
            case MOBS -> entity instanceof Mob;
            case PLAYERS -> entity instanceof Player;
            default -> true;
        });
        if (found.size() > MOST || order != Order.ANY || parts != Parts.WHOLE) {
            found.sort(Comparator.comparingDouble(entity -> entity.distanceToSqr(place.x, place.y, place.z)));
            found = found.subList(0, Math.min(found.size(), MOST));
        }
        if (order == Order.CHAIN) chain(found);
        var bodies = new ArrayList<Body>();
        int left = found.size();
        for (var entity : found) {
            left--;
            if (parts != Parts.WHOLE) {
                var limbs = EntityLimbs.of(entity).stream().filter(limb -> parts.has(limb.kind())).toList();
                // each of those that are left needs one at least
                boolean fits = bodies.size() + limbs.size() + (parts == Parts.LIMBS ? left : 0) <= MOST;
                if (fits) for (var limb : limbs) bodies.add(body(limb, origin, entity.getId()));
                if (parts != Parts.LIMBS || fits && !limbs.isEmpty()) continue;
            }
            var box = entity.getBoundingBox();
            var center = box.getCenter();
            double mx = entity.getX() - entity.xo, my = entity.getY() - entity.yo, mz = entity.getZ() - entity.zo;
            // it did not walk there
            if (mx * mx + my * my + mz * mz > CollisionScene.MAX_TARGET_MOTION * CollisionScene.MAX_TARGET_MOTION) mx = my = mz = 0;
            bodies.add(new Body(between(center.x, center.y, center.z, mx, my, mz, origin, ahead), 0, new Quaternionf(),
                    new Vector3f((float) box.getXsize() / 2, (float) box.getYsize() / 2, (float) box.getZsize() / 2), 0,
                    new Vector3f((float) mx, (float) my, (float) mz).mul(20), entity.getId()));
        }
        return bodies;
    }
}
