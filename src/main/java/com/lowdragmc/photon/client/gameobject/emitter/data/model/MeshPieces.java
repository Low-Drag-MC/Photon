package com.lowdragmc.photon.client.gameobject.emitter.data.model;

import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.stream.IntStream;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The submeshes of a mesh as things of their own: each lies in the box that fits it best, and {@link #mesh()} has all
 * of them with that box one wide, high and long around the origin. {@link Piece} says how to put them back.
 */
public final class MeshPieces {
    /**
     * @param middle of its box, in the mesh
     * @param turn   from its box to the mesh
     * @param box    the edges of it
     * @param bonds  the pieces that share a face with it, or lie against it or in it when they are of another part of the model
     * @param bottom whether it reaches down as far as the mesh does
     * @param top    likewise up
     */
    public record Piece(Vector3f middle, Quaternionf turn, Vector3f box, int firstIndex, int indexCount, float volume, int[] bonds, boolean bottom,
                        boolean top) {
    }

    /** Nothing is flatter: what has no size cannot be scaled to one. */
    private static final float THINNEST = 1e-3f;
    private static final float WELD = 1e-3f;
    /** Dust of the cutting, which may have lost what it was cut from. */
    private static final float SPLINTER = 1 / 64f;
    /** How much smaller a box has to be to be worth turning. */
    private static final float WORTH = 0.97f;

    private final PhotonMesh mesh;
    private final List<Piece> pieces;

    private MeshPieces(PhotonMesh mesh, List<Piece> pieces) {
        this.mesh = mesh;
        this.pieces = pieces;
    }

    public static MeshPieces of(PhotonMesh mesh) {
        return mesh.keep(MeshPieces.class, () -> take(mesh));
    }

    public PhotonMesh mesh() {
        return mesh;
    }

    public List<Piece> pieces() {
        return pieces;
    }

    /** The most steps from bond to bond it takes to a piece at the bottom, or one at the top, of those that have a way there. */
    public int farthest() {
        return Math.max(farthest(false), farthest(true));
    }

    private int farthest(boolean top) {
        var away = new int[pieces.size()];
        var queue = new IntArrayList();
        for (int i = 0; i < away.length; i++) {
            if (top ? !pieces.get(i).top : !pieces.get(i).bottom) continue;
            away[i] = 1;
            queue.add(i);
        }
        int most = 0;
        for (int i = 0; i < queue.size(); i++) {
            int piece = queue.getInt(i);
            most = Math.max(most, away[piece] - 1);
            for (int other : pieces.get(piece).bonds) {
                if (away[other] != 0) continue;
                away[other] = away[piece] + 1;
                queue.add(other);
            }
        }
        return most;
    }

    private static MeshPieces take(PhotonMesh whole) {
        var builder = new PhotonMesh.Builder();
        var pieces = new ArrayList<Piece>();
        if (whole.isEmpty()) return new MeshPieces(whole, pieces);
        var bonds = bonds(whole);
        float low = Float.MAX_VALUE, high = -Float.MAX_VALUE;
        for (int g = 1; g < whole.geometry().length; g += PhotonMesh.FLOATS_PER_GEOMETRY) {
            low = Math.min(low, whole.geometry()[g]);
            high = Math.max(high, whole.geometry()[g]);
        }
        float near = Math.max((high - low) * 0.01f, 1e-3f);
        int indexed = 0;
        for (int part = 0; part < whole.submeshCount(); part++) {
            int from = whole.submeshIndexStart(part), to = whole.submeshIndexEnd(part);
            var corners = new IntArrayList();
            var own = new Int2IntOpenHashMap();
            own.defaultReturnValue(-1);
            for (int i = from; i < to; i++) {
                if (own.putIfAbsent(whole.indices()[i], corners.size()) < 0) corners.add(whole.indices()[i]);
            }
            if (corners.isEmpty()) {
                pieces.add(new Piece(new Vector3f(), new Quaternionf(), new Vector3f(THINNEST), indexed, 0, 0, new int[0], false, false));
                builder.endSubmesh();
                continue;
            }
            var axes = axes(whole, from, to, corners);
            var least = new Vector3f();
            var most = new Vector3f();
            bounds(whole, corners, axes, least, most);
            var box = most.sub(least, new Vector3f()).max(new Vector3f(THINNEST));
            var center = least.add(most).mul(0.5f);
            float lowest = Float.MAX_VALUE, highest = -Float.MAX_VALUE;
            int first = -1;
            for (int vertex : corners) {
                int at = PhotonMesh.geometryOffset(vertex);
                lowest = Math.min(lowest, whole.geometry()[at + 1]);
                highest = Math.max(highest, whole.geometry()[at + 1]);
                int copy = copy(whole, vertex, builder, axes, center, box);
                if (first < 0) first = copy;
            }
            for (int t = from / 3; t < to / 3; t++) {
                int a = first + own.get(whole.indices()[t * 3]), b = first + own.get(whole.indices()[t * 3 + 1]), c = first + own.get(whole.indices()[t * 3 + 2]);
                if (whole.quadPaired(t) && t + 1 < to / 3) {
                    builder.quad(a, b, c, first + own.get(whole.indices()[t * 3 + 4]));
                    t++;
                } else {
                    builder.triangle(a, b, c);
                }
            }
            builder.endSubmesh();
            pieces.add(new Piece(axes.transform(center, new Vector3f()), new Quaternionf().setFromNormalized(axes), box, indexed, to - from,
                    volume(whole, from, to), bonds.get(part), lowest < low + near, highest > high - near));
            indexed += to - from;
        }
        return new MeshPieces(builder.build(), List.copyOf(pieces));
    }

    private static int copy(PhotonMesh whole, int vertex, PhotonMesh.Builder builder, Matrix3f axes, Vector3f center, Vector3f box) {
        var g = whole.geometry();
        var a = whole.attributes();
        int at = PhotonMesh.geometryOffset(vertex), uv = PhotonMesh.attributeOffset(vertex);
        var p = axes.transformTranspose(new Vector3f(g[at], g[at + 1], g[at + 2])).sub(center).div(box);
        // instances turn their normals and leave them as long as they are, whatever they do to the size
        var n = axes.transformTranspose(new Vector3f(g[at + 3], g[at + 4], g[at + 5]));
        int copy = builder.vertex(p.x, p.y, p.z, a[uv], a[uv + 1], n.x, n.y, n.z, a[uv + 2]);
        if (whole.spriteBounds().length > 0) builder.sprite(copy, 1, whole.spriteBounds(), PhotonMesh.spriteOffset(vertex));
        var colors = whole.vertexColors();
        if (colors != null) builder.color(copy, colors[vertex * 4], colors[vertex * 4 + 1], colors[vertex * 4 + 2], colors[vertex * 4 + 3]);
        for (int channel = 1; channel <= PhotonMesh.MAX_EXTRA_UV_CHANNELS; channel++) {
            var extra = whole.extraUv(channel);
            if (extra != null) builder.extraUv(channel, copy, extra[vertex * 2], extra[vertex * 2 + 1]);
        }
        return copy;
    }

    // ---- the box that fits -------------------------------------------------------------------

    private static Vector3f point(PhotonMesh mesh, int vertex) {
        int at = PhotonMesh.geometryOffset(vertex);
        return new Vector3f(mesh.geometry()[at], mesh.geometry()[at + 1], mesh.geometry()[at + 2]);
    }

    private static float bounds(PhotonMesh mesh, IntArrayList corners, Matrix3f axes, Vector3f least, Vector3f most) {
        least.set(Float.MAX_VALUE);
        most.set(-Float.MAX_VALUE);
        for (int vertex : corners) {
            var p = axes.transformTranspose(point(mesh, vertex));
            least.min(p);
            most.max(p);
        }
        return Math.max(most.x - least.x, THINNEST) * Math.max(most.y - least.y, THINNEST) * Math.max(most.z - least.z, THINNEST);
    }

    /** One side on a large face, another along one of its edges. */
    private static Matrix3f axes(PhotonMesh mesh, int from, int to, IntArrayList corners) {
        record Side(Vector3f normal, float[] area, List<Vector3f> edges) {
        }
        var sides = new ArrayList<Side>();
        for (int i = from; i < to; i += 3) {
            Vector3f a = point(mesh, mesh.indices()[i]), b = point(mesh, mesh.indices()[i + 1]), c = point(mesh, mesh.indices()[i + 2]);
            var normal = b.sub(a, new Vector3f()).cross(c.sub(a, new Vector3f()));
            float area = normal.length();
            if (area < 1e-9f) continue;
            normal.div(area);
            var side = sides.stream().filter(known -> Math.abs(known.normal.dot(normal)) > 0.999f).findFirst().orElse(null);
            if (side == null) sides.add(side = new Side(normal, new float[1], new ArrayList<>()));
            side.area[0] += area;
            side.edges.addAll(List.of(b.sub(a, new Vector3f()), c.sub(b, new Vector3f()), a.sub(c)));
        }
        sides.sort((a, b) -> Float.compare(b.area[0], a.area[0]));
        var best = new Matrix3f();
        var least = new Vector3f();
        var most = new Vector3f();
        float smallest = bounds(mesh, corners, best, least, most) * WORTH;
        for (var side : sides.subList(0, Math.min(sides.size(), 5))) {
            side.edges.sort((a, b) -> Float.compare(b.lengthSquared(), a.lengthSquared()));
            for (var edge : side.edges.subList(0, Math.min(side.edges.size(), 8))) {
                var along = new Vector3f(edge).sub(new Vector3f(side.normal).mul(edge.dot(side.normal)));
                if (along.lengthSquared() < 1e-10f) continue;
                along.normalize();
                var axes = new Matrix3f(along, side.normal, new Vector3f(along).cross(side.normal));
                float volume = bounds(mesh, corners, axes, least, most);
                if (volume >= smallest) continue;
                smallest = volume;
                best = axes;
            }
        }
        return best;
    }

    private static float volume(PhotonMesh mesh, int from, int to) {
        double sum = 0;
        for (int i = from; i < to; i += 3) {
            sum += point(mesh, mesh.indices()[i]).dot(point(mesh, mesh.indices()[i + 1]).cross(point(mesh, mesh.indices()[i + 2])));
        }
        return (float) Math.abs(sum / 6);
    }

    // ---- what holds together -----------------------------------------------------------------

    private static long key(double x, double y, double z) {
        return ((long) Math.floor(x) & 0x1FFFFF) << 42 | ((long) Math.floor(y) & 0x1FFFFF) << 21 | (long) Math.floor(z) & 0x1FFFFF;
    }

    /** Pieces are neighbours when they have three corners in common: a face. */
    private static List<int[]> bonds(PhotonMesh mesh) {
        int parts = mesh.submeshCount();
        var there = new Long2ObjectOpenHashMap<IntArrayList>();
        for (int part = 0; part < parts; part++) for (int i = mesh.submeshIndexStart(part); i < mesh.submeshIndexEnd(part); i++) {
            var p = point(mesh, mesh.indices()[i]).div(WELD);
            var here = there.computeIfAbsent(key(p.x, p.y, p.z), any -> new IntArrayList());
            if (!here.contains(part)) here.add(part);
        }
        var bonds = new ArrayList<int[]>();
        for (int part = 0; part < parts; part++) {
            var shared = new Int2IntOpenHashMap();
            var seen = new LongOpenHashSet();
            for (int i = mesh.submeshIndexStart(part); i < mesh.submeshIndexEnd(part); i++) {
                var p = point(mesh, mesh.indices()[i]).div(WELD);
                if (!seen.add(key(p.x, p.y, p.z))) continue;
                // the same corner may have been rounded into the cell next to it
                var met = new IntArrayList();
                for (int n = 0; n < 8; n++) {
                    var others = there.get(key(p.x + ((n & 1) - 0.5) * 0.2, p.y + ((n >> 1 & 1) - 0.5) * 0.2, p.z + ((n >> 2) - 0.5) * 0.2));
                    if (others == null) continue;
                    for (int other : others) if (other != part && !met.contains(other)) met.add(other);
                }
                for (int other : met) shared.addTo(other, 1);
            }
            bonds.add(shared.int2IntEntrySet().stream().filter(entry -> entry.getIntValue() > 2).mapToInt(Int2IntMap.Entry::getIntKey).sorted().toArray());
        }
        // of a splinter several corners can be one to it but not to its neighbour
        for (int part = 0; part < parts; part++) for (int other : bonds.get(part)) {
            if (Arrays.binarySearch(bonds.get(other), part) < 0) bonds.set(other, with(bonds.get(other), part));
        }
        joinSolids(mesh, bonds);
        return bonds;
    }

    /** The outside of a piece, as if it had no dents. */
    private record Hull(List<Vector3f> corners, List<Vector3f> normals, Vector3f least, Vector3f most) {
        static Hull of(PhotonMesh mesh, int part) {
            var corners = new HashSet<Vector3f>();
            var normals = new ArrayList<Vector3f>();
            var least = new Vector3f(Float.MAX_VALUE);
            var most = new Vector3f(-Float.MAX_VALUE);
            for (int i = mesh.submeshIndexStart(part); i < mesh.submeshIndexEnd(part); i += 3) {
                Vector3f a = point(mesh, mesh.indices()[i]), b = point(mesh, mesh.indices()[i + 1]), c = point(mesh, mesh.indices()[i + 2]);
                for (var corner : List.of(a, b, c)) {
                    if (!corners.add(corner)) continue;
                    least.min(corner);
                    most.max(corner);
                }
                var normal = b.sub(a, new Vector3f()).cross(c.sub(a, new Vector3f()));
                float area = normal.length();
                if (area < 1e-9f) continue;
                normal.div(area);
                if (normals.stream().noneMatch(known -> Math.abs(known.dot(normal)) > 0.999f)) normals.add(normal);
            }
            return new Hull(List.copyOf(corners), normals, least, most);
        }

        /** @param faces whether it is not enough that they meet in an edge or a corner */
        boolean touches(Hull other, boolean faces) {
            for (int axis = 0; axis < 3; axis++) {
                if (least.get(axis) > other.most.get(axis) + WELD || other.least.get(axis) > most.get(axis) + WELD) return false;
            }
            Vector3f against = null;
            for (var axes : List.of(normals, other.normals)) for (var axis : axes) {
                float low = Float.MAX_VALUE, high = -Float.MAX_VALUE, otherLow = Float.MAX_VALUE, otherHigh = -Float.MAX_VALUE;
                for (var corner : corners) {
                    low = Math.min(low, corner.dot(axis));
                    high = Math.max(high, corner.dot(axis));
                }
                for (var corner : other.corners) {
                    otherLow = Math.min(otherLow, corner.dot(axis));
                    otherHigh = Math.max(otherHigh, corner.dot(axis));
                }
                float in = Math.min(high - otherLow, otherHigh - low);
                if (in < -WELD) return false;
                if (in > WELD || !faces) continue;
                if (against != null && Math.abs(against.dot(axis)) < 0.99f) return false;
                against = axis;
            }
            return true;
        }

        boolean isSplinter() {
            return most.distance(least) < SPLINTER;
        }

        /** Between the boxes around them. */
        float apart(Hull other) {
            return new Vector3f(least).sub(other.most).max(new Vector3f(other.least).sub(most)).max(new Vector3f()).length();
        }
    }

    /** A model can be made of several solids that are only put together, like the limbs of a creature: those have no corners in common. */
    private static void joinSolids(PhotonMesh mesh, List<int[]> bonds) {
        var solids = new int[bonds.size()];
        int count = 0;
        for (int part = 0; part < solids.length; part++) {
            if (solids[part] != 0) continue;
            solids[part] = ++count;
            var queue = IntArrayList.of(part);
            for (int i = 0; i < queue.size(); i++) for (int other : bonds.get(queue.getInt(i))) {
                if (solids[other] != 0) continue;
                solids[other] = count;
                queue.add(other);
            }
        }
        if (count < 2) return;
        var hulls = IntStream.range(0, solids.length).mapToObj(part -> Hull.of(mesh, part)).toList();
        for (int a = 0; a < solids.length; a++) for (int b = a + 1; b < solids.length; b++) {
            if (solids[a] != solids[b] && hulls.get(a).touches(hulls.get(b), true)) join(bonds, a, b);
        }
        for (int a = 0; a < solids.length; a++) {
            if (bonds.get(a).length > 0) continue;
            var alone = hulls.get(a);
            int nearest = -1;
            for (int b = 0; b < solids.length; b++) {
                if (a == b) continue;
                if (alone.touches(hulls.get(b), false)) join(bonds, a, b);
                else if (!hulls.get(b).isSplinter() && (nearest < 0 || alone.apart(hulls.get(b)) < alone.apart(hulls.get(nearest)))) nearest = b;
            }
            if (bonds.get(a).length == 0 && nearest >= 0 && alone.isSplinter()) join(bonds, a, nearest);
        }
    }

    private static void join(List<int[]> bonds, int a, int b) {
        bonds.set(a, with(bonds.get(a), b));
        bonds.set(b, with(bonds.get(b), a));
    }

    private static int[] with(int[] pieces, int another) {
        return IntStream.concat(IntStream.of(pieces), IntStream.of(another)).sorted().toArray();
    }
}
