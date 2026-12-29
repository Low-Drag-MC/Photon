package com.lowdragmc.photon.client.vfx.data;

import com.google.common.collect.MapMaker;
import com.lowdragmc.photon.client.collision.CollisionScene;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.EntityForm;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.PhotonMesh;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * The boxes an entity is drawn with, armor and all, and how each of them moves and turns. None for one that is not
 * drawn with boxes. Render thread only.
 */
public final class EntityLimbs {
    /** What a limb is, by how the kind of entity stands. In the order {@link BodyData} has them in. */
    public enum Kind {
        RIGHT_HAND, LEFT_HAND, RIGHT_FOOT, LEFT_FOOT, HEAD, OTHER
    }

    /**
     * @param center   of the box, in the world
     * @param end      the middle of the side the limb ends with, from the center
     * @param velocity of the center, in blocks a second
     * @param spin     the axis it turns around, as long as the radians a second
     */
    public record Limb(Kind kind, Vector3d center, Quaternionf turn, Vector3f extent, Vector3f end, Vector3f velocity, Vector3f spin) {
    }

    public static final int MOST = 24;
    private static final float THINNEST = 0.01f;
    /** In ticks: what the speed is taken over at least, and after how long nothing is known about it. */
    private static final double SHORTEST = 0.5, LONGEST = 10;

    private static final Map<Entity, EntityLimbs> KNOWN = new MapMaker().weakKeys().makeMap();

    /** A corner of a box and those next to it, as numbers of vertices. {@code z} is -1 for one that is flat. */
    private record Box(int corner, int x, int y, int z) {
        private Placed in(float[] geometry) {
            var from = point(geometry, corner);
            var right = point(geometry, x).sub(from);
            var up = point(geometry, y).sub(from);
            var back = z < 0 ? new Vector3f() : point(geometry, z).sub(from);
            var center = new Vector3f(right).add(up).add(back).mul(0.5f).add(from);
            var extent = new Vector3f(right.length(), up.length(), back.length()).mul(0.5f);
            right.div(Math.max(extent.x * 2, 1e-6f));
            up.div(Math.max(extent.y * 2, 1e-6f));
            // to the other side at times, which a box does not mind but a rotation does
            var turn = new Quaternionf().setFromNormalized(new Matrix3f(right, up, right.cross(up, new Vector3f())));
            return new Placed(center, turn, extent.max(new Vector3f(THINNEST)));
        }
    }

    private record Placed(Vector3f center, Quaternionf turn, Vector3f extent) {
        private float volume() {
            return extent.x * extent.y * extent.z;
        }

        private Vector3f corner(int i) {
            return turn.transform(new Vector3f((i & 1) == 0 ? -extent.x : extent.x, (i & 2) == 0 ? -extent.y : extent.y, (i & 4) == 0 ? -extent.z : extent.z)).add(center);
        }

        private float reach(int axis) {
            var way = turn.transformInverse(new Vector3f().setComponent(axis, 1)).absolute();
            return way.dot(extent);
        }

        private boolean holds(Placed other) {
            for (int i = 0; i < 8; i++) {
                var corner = turn.transformInverse(other.corner(i).sub(center)).absolute().sub(extent);
                if (Math.max(corner.x, Math.max(corner.y, corner.z)) > 1e-3f) return false;
            }
            return true;
        }

        private int longest() {
            return extent.maxComponent();
        }

        private Vector3f end(int side) {
            var end = new Vector3f().setComponent(side / 2, (side & 1) == 0 ? -extent.get(side / 2) : extent.get(side / 2));
            return turn.transform(end);
        }
    }

    /** @param end the side it ends with: the axis twice, and one more for the far one */
    private record Part(Box box, Kind kind, int end) {
    }

    private record Pose(double time, Vector3d place, List<Placed> limbs) {
    }

    @Nullable
    private PhotonMesh mesh;
    private List<Part> parts = List.of();
    @Nullable
    private Pose last, before;
    private int pose;
    private List<Limb> limbs = List.of();

    private EntityLimbs() {
    }

    public static List<Limb> of(Entity entity) {
        var known = KNOWN.computeIfAbsent(entity, any -> new EntityLimbs());
        known.update(entity, EntityForm.of(entity, true));
        return known.limbs;
    }

    private void update(Entity entity, EntityForm form) {
        if (mesh == form.mesh() && pose == form.pose()) return;
        pose = form.pose();
        if (mesh != form.mesh()) {
            mesh = form.mesh();
            parts = parts(mesh, form.geometry(), EntityForm.figure(entity.getType(), false), entity instanceof LivingEntity living ? living.yBodyRot : entity.getYRot());
            last = before = null;
        }
        var geometry = form.geometry();
        var now = new Pose(form.time(), new Vector3d(form.place()), parts.stream().map(part -> part.box.in(geometry)).toList());
        if (last == null || now.time < last.time) {
            last = now;
            before = null;
        } else if (now.time - last.time >= SHORTEST) {
            before = last;
            last = now;
        }
        var from = before == null ? last : before;
        double ticks = now.time - from.time;
        var way = now.place.sub(from.place, new Vector3d());
        boolean moves = ticks > 0.01 && ticks < LONGEST && way.length() <= CollisionScene.MAX_TARGET_MOTION * Math.max(ticks, 1);
        var limbs = new ArrayList<Limb>();
        for (int i = 0; i < parts.size(); i++) {
            var limb = now.limbs.get(i);
            var velocity = new Vector3f();
            var spin = new Vector3f();
            if (moves) {
                float rate = (float) (20 / ticks);
                var was = from.limbs.get(i);
                velocity.set(way).add(limb.center).sub(was.center).mul(rate);
                var turned = limb.turn.mul(was.turn.conjugate(new Quaternionf()), new Quaternionf());
                if (turned.w < 0) turned.set(-turned.x, -turned.y, -turned.z, -turned.w);
                spin.set(turned.x, turned.y, turned.z);
                float sine = spin.length();
                if (sine > 1e-6f) spin.mul(2 * (float) Math.atan2(sine, turned.w) / sine * rate);
            }
            var part = parts.get(i);
            limbs.add(new Limb(part.kind, new Vector3d(limb.center).add(now.place), limb.turn, limb.extent, limb.end(part.end), velocity, spin));
        }
        this.limbs = limbs;
    }

    private static Vector3f point(float[] geometry, int vertex) {
        int at = PhotonMesh.geometryOffset(vertex);
        return new Vector3f(geometry[at], geometry[at + 1], geometry[at + 2]);
    }

    /** As it would be if it looked south, as those do that stand still. */
    private static float[] straight(float[] geometry, float yaw) {
        var turned = geometry.clone();
        var at = new Vector3f();
        for (int i = 0; i < turned.length; i += PhotonMesh.FLOATS_PER_GEOMETRY) {
            at.set(turned[i], turned[i + 1], turned[i + 2]).rotateY((float) Math.toRadians(yaw));
            turned[i] = at.x;
            turned[i + 2] = at.z;
        }
        return turned;
    }

    /** @param standing what an entity of this kind looks like while it stands still, if it is made of the same */
    private static List<Part> parts(PhotonMesh mesh, float[] geometry, @Nullable EntityForm standing, float yaw) {
        var boxes = new ArrayList<Box>();
        int first = 0, body = 0;
        for (int submesh = 0; submesh < mesh.submeshCount(); submesh++) {
            int from = mesh.submeshIndexStart(submesh), to = mesh.submeshIndexEnd(submesh), end = first;
            for (int i = from; i < to; i++) end = Math.max(end, mesh.indices()[i] + 1);
            if (to > from && mesh.quadPaired(from / 3)) boxes(geometry, first, end, boxes);
            first = end;
            if (submesh == 0) body = end;
        }
        boolean known = standing != null && standing.mesh().vertexCount() == body;
        var still = known ? standing.geometry() : straight(geometry, yaw);
        int own = body;
        var bare = boxes.stream().filter(box -> known ? box.corner < own : boxes.stream().noneMatch(other -> other != box && isWithin(box, other, geometry))).toList();
        var parts = new ArrayList<>(kinds(bare, still));
        for (var box : boxes) if (!bare.contains(box)) parts.add(new Part(box, Kind.OTHER, box.in(geometry).longest() * 2 + 1));
        // hats, sleeves and armor go around what they are on, and move with it
        parts.sort(Comparator.comparingDouble(part -> -part.box.in(geometry).volume()));
        var kept = new ArrayList<Part>();
        for (var part : parts) {
            var placed = part.box.in(geometry);
            int around = -1;
            for (int i = 0; i < kept.size() && around < 0; i++) if (kept.get(i).box.in(geometry).holds(placed)) around = i;
            if (around < 0) {
                kept.add(part);
            } else if (kept.get(around).kind == Kind.OTHER && part.kind != Kind.OTHER) {
                var outer = kept.get(around).box;
                kept.set(around, new Part(outer, part.kind, side(outer.in(geometry), placed.end(part.end))));
            }
        }
        var most = new ArrayList<>(kept.subList(0, Math.min(kept.size(), MOST)));
        most.sort(Comparator.comparing(Part::kind));
        return List.copyOf(most);
    }

    private static boolean isWithin(Box box, Box other, float[] geometry) {
        var placed = box.in(geometry);
        var around = other.in(geometry);
        return placed.volume() < around.volume() && around.holds(placed);
    }

    /** The one of its six sides that points most into a direction. */
    private static int side(Placed box, Vector3f way) {
        var own = box.turn.transformInverse(new Vector3f(way));
        int axis = own.maxComponent();
        return axis * 2 + (own.get(axis) > 0 ? 1 : 0);
    }

    /** Models are made of boxes with six sides, one after the other. */
    private static void boxes(float[] geometry, int first, int end, List<Box> boxes) {
        for (int at = first; at + 4 <= end; ) {
            var corners = new IntArrayList();
            int next = at;
            for (int sides = 0; sides < 6 && next + 4 <= end; sides++, next += 4) {
                int before = corners.size();
                for (int v = next; v < next + 4; v++) {
                    var point = point(geometry, v);
                    if (corners.intStream().noneMatch(known -> point(geometry, known).distanceSquared(point) < 1e-9f)) corners.add(v);
                }
                // the first two may lie across from each other, and have all of the corners then
                if (corners.size() > 8 || sides > 1 && corners.size() > before && before == 8) {
                    corners.size(before);
                    break;
                }
            }
            // one of the sides may be left out
            var box = next - at >= 20 ? box(geometry, corners) : null;
            if (box != null) boxes.add(box);
            at = box == null ? at + 4 : next;
        }
    }

    @Nullable
    private static Box box(float[] geometry, IntArrayList corners) {
        if (corners.size() != 8 && corners.size() != 4) return null;
        var from = point(geometry, corners.getInt(0));
        var others = new IntArrayList(corners.subList(1, corners.size()));
        others.sort((a, b) -> Float.compare(point(geometry, a).distanceSquared(from), point(geometry, b).distanceSquared(from)));
        var edges = new IntArrayList();
        var far = new Vector3f(from);
        for (int corner : others) {
            var edge = point(geometry, corner).sub(from);
            boolean square = edges.intStream().allMatch(other -> Math.abs(point(geometry, other).sub(from).angleCos(edge)) < 0.05f);
            if (!square) continue;
            edges.add(corner);
            far.add(edge);
        }
        if (edges.size() != (corners.size() == 8 ? 3 : 2)) return null;
        if (corners.intStream().noneMatch(corner -> point(geometry, corner).distance(far) < 0.05f * far.distance(from))) return null;
        return new Box(corners.getInt(0), edges.getInt(0), edges.getInt(1), edges.size() == 3 ? edges.getInt(2) : -1);
    }

    private static List<Part> kinds(List<Box> boxes, float[] still) {
        var placed = boxes.stream().map(box -> box.in(still)).toList();
        var kinds = new Kind[placed.size()];
        Arrays.fill(kinds, Kind.OTHER);
        float floor = Float.MAX_VALUE, top = -Float.MAX_VALUE, volume = 0;
        int largest = -1;
        for (int i = 0; i < kinds.length; i++) {
            var box = placed.get(i);
            floor = Math.min(floor, box.center.y - box.reach(1));
            top = Math.max(top, box.center.y + box.reach(1));
            if (box.volume() <= volume) continue;
            volume = box.volume();
            largest = i;
        }
        float tall = top - floor;
        int feet = 0, head = -1;
        for (int i = 0; i < kinds.length; i++) {
            var box = placed.get(i);
            if (i != largest && box.center.y - box.reach(1) < floor + 0.06f * tall && Math.abs(box.center.x) > 0.02f * tall) {
                kinds[i] = box.center.x < 0 ? Kind.RIGHT_FOOT : Kind.LEFT_FOOT;
                feet++;
            } else if (kinds.length > 1 && box.volume() > 0.15f * volume && (head < 0 || box.center.y > placed.get(head).center.y)) {
                head = i;
            }
        }
        if (head >= 0) kinds[head] = Kind.HEAD;
        // what has two feet has hands
        if (feet <= 2) {
            float widest = 0;
            var hands = new IntArrayList();
            for (int i = 0; i < kinds.length; i++) {
                if (kinds[i] != Kind.OTHER || i == largest || !isArm(placed, i, tall)) continue;
                hands.add(i);
                widest = Math.max(widest, Math.abs(placed.get(i).center.x));
            }
            for (int i : hands) {
                float side = placed.get(i).center.x;
                if (Math.abs(side) > 0.8f * widest) kinds[i] = side < 0 ? Kind.RIGHT_HAND : Kind.LEFT_HAND;
            }
        }
        var middle = largest < 0 ? new Vector3f() : placed.get(largest).center;
        var parts = new ArrayList<Part>();
        for (int i = 0; i < kinds.length; i++) {
            var box = placed.get(i);
            int axis = box.longest(), end = axis * 2;
            float best = -Float.MAX_VALUE;
            for (int side = axis * 2; side < axis * 2 + 2; side++) {
                var at = box.end(side).add(box.center);
                // arms that hang from their middle are as far with one end as with the other
                float far = kinds[i] == Kind.RIGHT_FOOT || kinds[i] == Kind.LEFT_FOOT ? -at.y : at.distance(middle) - 0.35f * at.y;
                if (far <= best) continue;
                best = far;
                end = side;
            }
            parts.add(new Part(boxes.get(i), kinds[i], end));
        }
        return parts;
    }

    /** Long, and there is another one like it on the other side. */
    private static boolean isArm(List<Placed> boxes, int i, float tall) {
        var box = boxes.get(i);
        float side = box.center.x, longest = box.extent.get(box.longest());
        var others = new Vector3f(box.extent).setComponent(box.longest(), 0);
        if (Math.abs(side) < 0.02f * tall || longest < 1.3f * others.get(others.maxComponent())) return false;
        return boxes.stream().anyMatch(other -> Math.abs(other.center.x + side) < 0.25f * Math.abs(side) && Math.abs(other.center.y - box.center.y) < 0.15f * tall
                && Math.abs(other.volume() - box.volume()) < 0.4f * box.volume());
    }
}
