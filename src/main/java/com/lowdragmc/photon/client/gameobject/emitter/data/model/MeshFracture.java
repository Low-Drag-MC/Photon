package com.lowdragmc.photon.client.gameobject.emitter.data.model;

import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * Cuts a mesh into pieces: each is what lies nearer to one of a number of points than to the others, closed again where
 * it was cut. A piece that falls apart into several becomes several. The result is the same mesh with one submesh for
 * each piece; the first extra uv of a vertex is 1 on the faces that were inside.
 *
 * <p>Works on anything that consists of closed surfaces, also ones that run into each other, as the boxes of a creature
 * do. What is open, like a cape, is cut and stays open.</p>
 */
public final class MeshFracture {
    /** The channel of {@link PhotonMesh#extraUv} that tells the new faces from the old ones. */
    public static final int INSIDE_UV = 1;
    private static final double EPSILON = 1e-6;
    private static final double WELD = 1e4;
    /** Blocks are centred on whole numbers. */
    private static final double LATTICE = 0.5;

    /**
     * @param uneven      0 for pieces of about the same size, 1 for what luck brings
     * @param insideShade how bright the new faces are, next to 1 for the old ones
     * @param insideScale how often their texture repeats in a block
     * @param gathered    how much smaller the pieces are around {@code focus} than far from it, 0 for not at all
     * @param hollow      only its skin, in sheets: what was cut stays open
     */
    public record Settings(int pieces, int seed, float uneven, float insideShade, float insideScale, float gathered, Vector3f focus, boolean hollow) {
        public Settings(int pieces, int seed, float uneven, float insideShade, float insideScale) {
            this(pieces, seed, uneven, insideShade, insideScale, 0, new Vector3f(), false);
        }
    }

    /** What is found inside at a place: the bounds of a sprite in its atlas. Null for a texture that is all its own. */
    public interface Insides {
        @Nullable
        float[] sprite(double x, double y, double z);
    }

    private static final class Corner {
        final double x, y, z;
        final float u, v, nx, ny, nz;
        @Nullable
        final float[] color;

        Corner(double x, double y, double z, float u, float v, float nx, float ny, float nz, @Nullable float[] color) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.u = u;
            this.v = v;
            this.nx = nx;
            this.ny = ny;
            this.nz = nz;
            this.color = color;
        }

        private static boolean before(Corner a, Corner b) {
            return a.x != b.x ? a.x < b.x : a.y != b.y ? a.y < b.y : a.z < b.z;
        }

        /** Where the way from one to the other is on a plane they are {@code da} and {@code db} away from. The same whichever comes first. */
        static Corner between(Corner a, Corner b, double da, double db) {
            if (!before(a, b)) return between(b, a, db, da);
            double t = da / (da - db);
            float f = (float) t;
            float[] color = null;
            if (a.color != null && b.color != null) {
                color = new float[4];
                for (int i = 0; i < 4; i++) color[i] = a.color[i] + (b.color[i] - a.color[i]) * f;
            }
            return new Corner(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.z + (b.z - a.z) * t, a.u + (b.u - a.u) * f, a.v + (b.v - a.v) * f,
                    a.nx + (b.nx - a.nx) * f, a.ny + (b.ny - a.ny) * f, a.nz + (b.nz - a.nz) * f, color);
        }
    }

    /** A flat convex face, counterclockwise from outside. */
    private record Face(Corner[] corners, @Nullable float[] sprite, float shade, boolean inside) {
        Face with(List<Corner> others) {
            return new Face(others.toArray(Corner[]::new), sprite, shade, inside);
        }
    }

    /** How often a sprite repeats on one new face at most; it gets larger then. */
    private static final int MOST_TILES = 1024;

    private final Settings settings;
    private final Insides insides;
    private final Random random;

    private MeshFracture(Settings settings, Insides insides) {
        this.settings = settings;
        this.insides = insides;
        this.random = new Random(settings.seed * 341873128712L + settings.pieces);
    }

    public static PhotonMesh cut(PhotonMesh mesh, Settings settings, Insides insides) {
        var faces = faces(mesh);
        return faces.isEmpty() ? PhotonMesh.EMPTY : new MeshFracture(settings, insides).cut(faces);
    }

    // ---- what there is -----------------------------------------------------------------------

    private static List<Face> faces(PhotonMesh mesh) {
        var faces = new ArrayList<Face>(mesh.triangleCount());
        var indices = mesh.indices();
        for (int t = 0; t < mesh.triangleCount(); t++) {
            int a = indices[t * 3], b = indices[t * 3 + 1], c = indices[t * 3 + 2];
            if (mesh.quadPaired(t) && t + 1 < mesh.triangleCount()) {
                var quad = new Corner[]{corner(mesh, a), corner(mesh, b), corner(mesh, c), corner(mesh, indices[t * 3 + 4])};
                if (isFlat(quad)) {
                    faces.add(face(mesh, a, quad));
                    t++;
                    continue;
                }
            }
            faces.add(face(mesh, a, corner(mesh, a), corner(mesh, b), corner(mesh, c)));
        }
        faces.removeIf(face -> area(face.corners).length() < 1e-12);
        return faces;
    }

    private static Face face(PhotonMesh mesh, int vertex, Corner... corners) {
        var bounds = mesh.spriteBounds();
        int at = PhotonMesh.spriteOffset(vertex);
        return new Face(corners, bounds.length == 0 ? null : Arrays.copyOfRange(bounds, at, at + PhotonMesh.FLOATS_PER_SPRITE), 1, false);
    }

    private static Corner corner(PhotonMesh mesh, int vertex) {
        var g = mesh.geometry();
        var a = mesh.attributes();
        var colors = mesh.vertexColors();
        int at = PhotonMesh.geometryOffset(vertex), uv = PhotonMesh.attributeOffset(vertex);
        return new Corner(g[at], g[at + 1], g[at + 2], a[uv], a[uv + 1], g[at + 3], g[at + 4], g[at + 5],
                colors == null ? null : Arrays.copyOfRange(colors, vertex * 4, vertex * 4 + 4));
    }

    private static boolean isFlat(Corner[] quad) {
        var first = area(quad[0], quad[1], quad[2]);
        var second = area(quad[0], quad[2], quad[3]);
        return first.dot(second) > 0.99999 * first.length() * second.length() && first.lengthSquared() > 0;
    }

    /** As long as the face is large, twice over, and square to it. */
    private static Vector3d area(Corner... corners) {
        var area = new Vector3d();
        var o = corners[0];
        for (int i = 1; i + 1 < corners.length; i++) {
            var a = corners[i];
            var b = corners[i + 1];
            area.add(new Vector3d(a.x - o.x, a.y - o.y, a.z - o.z).cross(b.x - o.x, b.y - o.y, b.z - o.z));
        }
        return area;
    }

    // ---- where to cut ------------------------------------------------------------------------

    private List<Vector3d> seeds(List<Face> faces) {
        var low = new Vector3d(Double.MAX_VALUE);
        var high = new Vector3d(-Double.MAX_VALUE);
        for (var face : faces) for (var c : face.corners) {
            low.min(new Vector3d(c.x, c.y, c.z));
            high.max(new Vector3d(c.x, c.y, c.z));
        }
        int wanted = Math.max(settings.pieces, 1), enough = wanted * 6;
        var within = new ArrayList<Vector3d>();
        for (int tries = 0; !settings.hollow && within.size() < enough && tries < 12; tries++) {
            var points = new ArrayList<Vector3d>();
            for (int i = 0; i < enough; i++) points.add(new Vector3d(random.nextDouble(), random.nextDouble(), random.nextDouble()).mul(high.sub(low, new Vector3d())).add(low));
            within.addAll(points.parallelStream().filter(p -> isWithin(faces, p)).toList());
        }
        // nothing but open surfaces has no inside
        while (within.size() < (settings.hollow ? enough : wanted)) {
            var corners = faces.get(random.nextInt(faces.size())).corners;
            double s = Math.sqrt(random.nextDouble()), t = random.nextDouble();
            var a = corners[0];
            var b = corners[1 + random.nextInt(corners.length - 2)];
            var c = corners[Arrays.asList(corners).indexOf(b) + 1];
            within.add(new Vector3d(a.x + s * (b.x - a.x + t * (c.x - b.x)), a.y + s * (b.y - a.y + t * (c.y - b.y)), a.z + s * (b.z - a.z + t * (c.z - b.z))));
        }
        var focus = new Vector3d(settings.focus);
        double reach = 1e-9;
        for (var point : within) reach = Math.max(reach, point.distance(focus));
        double farthestAway = reach, power = settings.gathered * 3;
        if (power > 0) for (var point : within) point.sub(focus).mul(Math.pow(point.length() / farthestAway, power)).add(focus);
        int candidates = Math.max(1, Math.round(10 * (1 - settings.uneven)));
        var seeds = new ArrayList<Vector3d>();
        for (int i = 0; i < wanted; i++) {
            Vector3d best = null;
            double farthest = -1;
            for (int k = 0; k < candidates; k++) {
                var candidate = within.get(random.nextInt(within.size()));
                double near = Double.MAX_VALUE;
                for (var seed : seeds) near = Math.min(near, seed.distanceSquared(candidate));
                // as far from the others as they are large where it is
                if (power > 0) near /= Math.pow(Math.max(candidate.distance(focus) / farthestAway, 0.01), 2 * power / (1 + power));
                if (near > farthest) {
                    farthest = near;
                    best = candidate;
                }
            }
            if (farthest > EPSILON) seeds.add(best);
        }
        return seeds;
    }

    /** Whether what is straight above has been entered more often than left. */
    private static boolean isWithin(List<Face> faces, Vector3d p) {
        int turns = 0;
        for (var face : faces) {
            var c = face.corners;
            for (int i = 1; i + 1 < c.length; i++) turns += above(p, c[0], c[i], c[i + 1]);
        }
        return turns > 0;
    }

    private static int above(Vector3d p, Corner a, Corner b, Corner c) {
        if (p.y > a.y && p.y > b.y && p.y > c.y || p.x < a.x && p.x < b.x && p.x < c.x || p.x > a.x && p.x > b.x && p.x > c.x) return 0;
        double ab = (b.x - a.x) * (p.z - a.z) - (b.z - a.z) * (p.x - a.x);
        double bc = (c.x - b.x) * (p.z - b.z) - (c.z - b.z) * (p.x - b.x);
        double ca = (a.x - c.x) * (p.z - c.z) - (a.z - c.z) * (p.x - c.x);
        boolean up = ab <= 0 && bc <= 0 && ca <= 0;
        if (!up && !(ab >= 0 && bc >= 0 && ca >= 0)) return 0;
        double all = ab + bc + ca;
        if (Math.abs(all) < 1e-14) return 0;
        double y = (a.y * bc + b.y * ca + c.y * ab) / all;
        return y < p.y ? 0 : up ? 1 : -1;
    }

    // ---- cutting -----------------------------------------------------------------------------

    private PhotonMesh cut(List<Face> whole) {
        var seeds = seeds(whole);
        var builder = new PhotonMesh.Builder();
        for (var cell : IntStream.range(0, seeds.size()).parallel().mapToObj(i -> apart(cell(whole, seeds, i))).toList()) for (var piece : cell) {
            for (var face : piece) if (face.inside) tiles(builder, face);
            else add(builder, face);
            builder.endSubmesh();
        }
        return builder.build();
    }

    /** What is nearer to one of the seeds than to the others. */
    private List<Face> cell(List<Face> whole, List<Vector3d> seeds, int i) {
        var own = seeds.get(i);
        var order = IntStream.range(0, seeds.size()).filter(j -> j != i).boxed().sorted(Comparator.comparingDouble(j -> seeds.get(j).distanceSquared(own))).toList();
        var faces = whole;
        double reach = reach(faces, own);
        for (int other : order) {
            if (seeds.get(other).distance(own) / 2 >= reach || faces.isEmpty()) break;
            // the same plane from both sides, to the last digit
            var a = seeds.get(Math.min(i, other));
            var b = seeds.get(Math.max(i, other));
            var normal = b.sub(a, new Vector3d()).normalize();
            double level = normal.dot(a.add(b, new Vector3d()).mul(0.5));
            faces = clip(faces, normal, level, i < other ? 1 : -1);
            reach = reach(faces, own);
        }
        return faces;
    }

    private static double reach(List<Face> faces, Vector3d from) {
        double most = 0;
        for (var face : faces) for (var c : face.corners) most = Math.max(most, from.distanceSquared(c.x, c.y, c.z));
        return Math.sqrt(most);
    }

    /** What is below the plane, or above it for a {@code side} of -1, closed where it was cut. */
    private List<Face> clip(List<Face> faces, Vector3d normal, double level, int side) {
        List<Face> kept = null;
        var cuts = new ArrayList<Corner[]>();
        for (int f = 0; f < faces.size(); f++) {
            var face = faces.get(f);
            var corners = face.corners;
            var away = new double[corners.length];
            boolean above = false, below = false;
            for (int i = 0; i < corners.length; i++) {
                double d = side * (normal.x * corners[i].x + normal.y * corners[i].y + normal.z * corners[i].z - level);
                away[i] = Math.abs(d) < EPSILON ? 0 : d;
                above |= away[i] > 0;
                below |= away[i] < 0;
            }
            if (!above) {
                // a face in the very plane belongs to what it is the end of
                boolean stays = below || side * area(corners).dot(normal) > 0;
                if (stays && kept != null) kept.add(face);
                if (!stays && kept == null) kept = new ArrayList<>(faces.subList(0, f));
                continue;
            }
            if (kept == null) kept = new ArrayList<>(faces.subList(0, f));
            if (!below) continue;
            var left = new ArrayList<Corner>(corners.length + 1);
            Corner out = null, in = null;
            for (int i = 0; i < corners.length; i++) {
                int n = (i + 1) % corners.length;
                if (away[i] <= 0) left.add(corners[i]);
                if (away[i] < 0 && away[n] > 0) left.add(out = Corner.between(corners[i], corners[n], away[i], away[n]));
                if (away[i] > 0 && away[n] < 0) left.add(in = Corner.between(corners[i], corners[n], away[i], away[n]));
                if (away[i] == 0 && away[n] > 0) out = corners[i];
                if (away[i] > 0 && away[n] == 0) in = corners[n];
            }
            if (left.size() < 3) continue;
            kept.add(face.with(left));
            if (out != null && in != null && out != in) cuts.add(new Corner[]{in, out});
        }
        if (kept == null) return faces;
        if (!cuts.isEmpty() && !settings.hollow) close(kept, cuts, side > 0 ? normal : normal.negate(new Vector3d()));
        return kept;
    }

    private static long key(double x, double y, double z) {
        return Math.round(x * WELD) * 73856093L ^ Math.round(y * WELD) * 19349663L * 31 ^ Math.round(z * WELD) * 83492791L * 961;
    }

    private static long key(Corner c) {
        return key(c.x, c.y, c.z);
    }

    /** Adds the faces that close it, from the edges of the cut: those run around what was solid. */
    private void close(List<Face> kept, List<Corner[]> cuts, Vector3d normal) {
        var loops = loops(cuts);
        if (loops.isEmpty()) return;
        var across = (Math.abs(normal.y) < 0.9 ? new Vector3d(0, 1, 0) : new Vector3d(1, 0, 0)).cross(normal).normalize();
        var up = new Vector3d(normal).cross(across);
        var flat = new ArrayList<double[][]>();
        for (var loop : loops) {
            var points = new double[loop.size()][];
            for (int i = 0; i < points.length; i++) {
                var c = loop.get(i);
                points[i] = new double[]{across.x * c.x + across.y * c.y + across.z * c.z, up.x * c.x + up.y * c.y + up.z * c.z};
            }
            flat.add(points);
        }
        if (loops.size() == 1 && isConvex(flat.getFirst())) {
            kept.add(inside(loops.getFirst(), normal));
            return;
        }
        double level = normal.dot(new Vector3d(loops.getFirst().getFirst().x, loops.getFirst().getFirst().y, loops.getFirst().getFirst().z));
        for (var part : fill(flat)) {
            var corners = new ArrayList<Corner>();
            for (var p : part) {
                var at = new Vector3d(across).mul(p[0]).add(new Vector3d(up).mul(p[1])).add(new Vector3d(normal).mul(level));
                corners.add(new Corner(at.x, at.y, at.z, 0, 0, 0, 0, 0, null));
            }
            kept.add(inside(corners, normal));
        }
    }

    private Face inside(List<Corner> corners, Vector3d normal) {
        var plain = new Corner[corners.size()];
        for (int i = 0; i < plain.length; i++) {
            var c = corners.get(i);
            plain[i] = new Corner(c.x, c.y, c.z, 0, 0, (float) normal.x, (float) normal.y, (float) normal.z, null);
        }
        return new Face(plain, null, settings.insideShade, true);
    }

    /** Edges joined end to end. Where a surface has a gap, a straight line closes it. */
    private static List<List<Corner>> loops(List<Corner[]> cuts) {
        var starts = new Long2IntOpenHashMap();
        starts.defaultReturnValue(-1);
        var ends = new LongOpenHashSet();
        var next = new int[cuts.size()];
        for (int i = 0; i < next.length; i++) {
            next[i] = starts.put(key(cuts.get(i)[0]), i);
            ends.add(key(cuts.get(i)[1]));
        }
        var loops = new ArrayList<List<Corner>>();
        var used = new boolean[cuts.size()];
        // those first that nothing leads to
        for (int i = 0; i < used.length * 2; i++) {
            int first = i % used.length;
            if (used[first] || i < used.length && ends.contains(key(cuts.get(first)[0]))) continue;
            var loop = new ArrayList<Corner>();
            long begin = key(cuts.get(first)[0]);
            int at = first;
            while (at >= 0) {
                used[at] = true;
                loop.add(cuts.get(at)[0]);
                long end = key(cuts.get(at)[1]);
                if (end == begin) break;
                int last = at;
                at = starts.get(end);
                while (at >= 0 && used[at]) at = next[at];
                if (at < 0) loop.add(cuts.get(last)[1]);
            }
            if (loop.size() > 2) loops.add(loop);
        }
        return loops;
    }

    private static double cross(double[] o, double[] a, double[] b) {
        return (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0]);
    }

    /** Whether it goes left at every corner, and around only once. */
    private static boolean isConvex(double[][] loop) {
        double around = 0;
        for (int i = 0; i < loop.length; i++) {
            var a = loop[i];
            var b = loop[(i + 1) % loop.length];
            var c = loop[(i + 2) % loop.length];
            double left = cross(a, b, c);
            if (left < -1e-9) return false;
            around += Math.abs(Math.atan2(left, (b[0] - a[0]) * (c[0] - b[0]) + (b[1] - a[1]) * (c[1] - b[1])));
        }
        return around < 2 * Math.PI + 0.1;
    }

    private record Side(double fromX, double toX, int turn) {
        double middle() {
            return (fromX + toX) / 2;
        }
    }

    /** What loops go around at least once, as slices from bottom to top. Loops may cross, and lie in each other as holes. */
    private static List<double[][]> fill(List<double[][]> loops) {
        var edges = new ArrayList<double[]>();
        for (var loop : loops) for (int i = 0; i < loop.length; i++) {
            var a = loop[i];
            var b = loop[(i + 1) % loop.length];
            if (Math.abs(a[1] - b[1]) > 1e-9) edges.add(new double[]{a[0], a[1], b[0], b[1]});
        }
        var levels = new DoubleArrayList();
        for (var loop : loops) for (var p : loop) levels.add(p[1]);
        for (int i = 0; loops.size() > 1 && i < edges.size(); i++) for (int j = 0; j < i; j++) {
            var a = edges.get(i);
            var b = edges.get(j);
            double ax = a[2] - a[0], ay = a[3] - a[1], bx = b[2] - b[0], by = b[3] - b[1], both = ax * by - ay * bx;
            if (Math.abs(both) < 1e-14) continue;
            double s = ((b[0] - a[0]) * by - (b[1] - a[1]) * bx) / both, t = ((b[0] - a[0]) * ay - (b[1] - a[1]) * ax) / both;
            if (s > 0 && s < 1 && t > 0 && t < 1) levels.add(a[1] + ay * s);
        }
        levels.sort(null);
        var parts = new ArrayList<double[][]>();
        for (int i = 0; i + 1 < levels.size(); i++) {
            double low = levels.getDouble(i), high = levels.getDouble(i + 1);
            if (high - low < 1e-7) continue;
            double middle = (low + high) / 2;
            var sides = new ArrayList<Side>();
            for (var e : edges) {
                if (Math.min(e[1], e[3]) > middle || Math.max(e[1], e[3]) < middle) continue;
                double slope = (e[2] - e[0]) / (e[3] - e[1]);
                sides.add(new Side(e[0] + slope * (low - e[1]), e[0] + slope * (high - e[1]), e[3] < e[1] ? 1 : -1));
            }
            sides.sort((a, b) -> Double.compare(a.middle(), b.middle()));
            int turns = 0;
            Side left = null;
            for (var side : sides) {
                int before = turns;
                turns += side.turn;
                if (before <= 0 && turns > 0) left = side;
                if (before > 0 && turns <= 0 && left != null) slice(parts, left, side, low, high);
            }
        }
        return parts;
    }

    private static void slice(List<double[][]> parts, Side left, Side right, double low, double high) {
        boolean bottom = right.fromX - left.fromX > 1e-7, top = right.toX - left.toX > 1e-7;
        if (bottom && top) parts.add(new double[][]{{left.fromX, low}, {right.fromX, low}, {right.toX, high}, {left.toX, high}});
        else if (bottom) parts.add(new double[][]{{left.fromX, low}, {right.fromX, low}, {left.toX, high}});
        else if (top) parts.add(new double[][]{{left.fromX, low}, {right.toX, high}, {left.toX, high}});
    }

    /** What hangs together, as lists of its own. */
    private static List<List<Face>> apart(List<Face> faces) {
        if (faces.isEmpty()) return List.of();
        var parent = new int[faces.size()];
        for (int i = 0; i < parent.length; i++) parent[i] = i;
        var seen = new Long2IntOpenHashMap();
        seen.defaultReturnValue(-1);
        for (int i = 0; i < parent.length; i++) for (var corner : faces.get(i).corners) {
            int other = seen.putIfAbsent(key(corner), i);
            if (other >= 0) parent[root(parent, i)] = root(parent, other);
        }
        var pieces = new ArrayList<List<Face>>();
        var of = new Long2IntOpenHashMap();
        of.defaultReturnValue(-1);
        for (int i = 0; i < parent.length; i++) {
            int root = root(parent, i), piece = of.get(root);
            if (piece < 0) {
                of.put(root, piece = pieces.size());
                pieces.add(new ArrayList<>());
            }
            pieces.get(piece).add(faces.get(i));
        }
        return pieces;
    }

    private static int root(int[] parent, int i) {
        while (parent[i] != i) i = parent[i] = parent[parent[i]];
        return i;
    }

    // ---- what comes of it --------------------------------------------------------------------

    private static void add(PhotonMesh.Builder builder, Face face) {
        int first = -1;
        var corners = face.corners;
        for (var c : corners) {
            int vertex = builder.vertex((float) c.x, (float) c.y, (float) c.z, c.u, c.v, c.nx, c.ny, c.nz, face.shade);
            if (first < 0) first = vertex;
            if (c.color != null) builder.color(vertex, c.color[0], c.color[1], c.color[2], c.color[3]);
            builder.extraUv(INSIDE_UV, vertex, face.inside ? 1 : 0, 0);
        }
        for (int i = 1; i + 1 < corners.length; i++) builder.triangle(first, first + i, first + i + 1);
        if (face.sprite != null) builder.sprite(first, corners.length, face.sprite, 0);
    }

    /** A new face, seen along the axis it faces most. One with a sprite is cut where that repeats. */
    private void tiles(PhotonMesh.Builder builder, Face face) {
        var n = face.corners[0];
        float ax = Math.abs(n.nx), ay = Math.abs(n.ny), az = Math.abs(n.nz);
        int axis = ax > ay && ax > az ? 0 : ay > az ? 1 : 2;
        int across = axis == 0 ? 2 : 0, down = axis == 1 ? 2 : 1;
        double scale = Math.max(settings.insideScale, 1e-3);
        var center = new Vector3d();
        for (var c : face.corners) center.add(c.x, c.y, c.z);
        center.div(face.corners.length);
        double[] low = {Double.MAX_VALUE, Double.MAX_VALUE}, high = {-Double.MAX_VALUE, -Double.MAX_VALUE};
        for (var c : face.corners) for (int k = 0; k < 2; k++) {
            double at = of(c, k == 0 ? across : down) + LATTICE;
            low[k] = Math.min(low[k], at);
            high[k] = Math.max(high[k], at);
        }
        double wide = high[0] - low[0], tall = high[1] - low[1];
        if (insides.sprite(center.x, center.y, center.z) == null || !Double.isFinite(wide + tall)) {
            add(builder, mapped(face, face.corners, across, down, scale, 0, 0, null));
            return;
        }
        while ((wide * scale + 2) * (tall * scale + 2) > MOST_TILES) scale /= 2;
        for (int k = 0; k < 2; k++) {
            low[k] *= scale;
            high[k] *= scale;
        }
        for (double i = Math.floor(low[0]); i < high[0]; i++) for (double j = Math.floor(low[1]); j < high[1]; j++) {
            var part = within(within(List.of(face.corners), across, i / scale - LATTICE, (i + 1) / scale - LATTICE), down, j / scale - LATTICE, (j + 1) / scale - LATTICE);
            if (part.size() < 3) continue;
            var middle = new Vector3d();
            for (var c : part) middle.add(c.x, c.y, c.z);
            // just below the face: on it there may be another block
            middle.div(part.size()).sub(n.nx * 1e-3, n.ny * 1e-3, n.nz * 1e-3);
            add(builder, mapped(face, part.toArray(Corner[]::new), across, down, scale, i, j, insides.sprite(middle.x, middle.y, middle.z)));
        }
    }

    private static double of(Corner c, int axis) {
        return axis == 0 ? c.x : axis == 1 ? c.y : c.z;
    }

    private static List<Corner> within(List<Corner> corners, int axis, double low, double high) {
        return below(below(corners, axis, high, 1), axis, low, -1);
    }

    private static List<Corner> below(List<Corner> corners, int axis, double level, int side) {
        var left = new ArrayList<Corner>(corners.size() + 1);
        for (int i = 0; i < corners.size(); i++) {
            var a = corners.get(i);
            var b = corners.get((i + 1) % corners.size());
            double da = side * (of(a, axis) - level), db = side * (of(b, axis) - level);
            if (da <= 0) left.add(a);
            if (da < 0 && db > 0 || da > 0 && db < 0) left.add(Corner.between(a, b, da, db));
        }
        return left;
    }

    private static Face mapped(Face face, Corner[] corners, int across, int down, double scale, double i, double j, @Nullable float[] sprite) {
        var mapped = new Corner[corners.length];
        for (int k = 0; k < corners.length; k++) {
            var c = corners[k];
            double u = (of(c, across) + LATTICE) * scale - i, v = (of(c, down) + LATTICE) * scale - j;
            if (down == 1) v = sprite == null ? -v : 1 - v;
            if (sprite != null) {
                // not to the very edge, where the next sprite would shine through
                u = sprite[0] + (sprite[2] - sprite[0]) * Math.clamp(u, 0.002, 0.998);
                v = sprite[1] + (sprite[3] - sprite[1]) * Math.clamp(v, 0.002, 0.998);
            }
            mapped[k] = new Corner(c.x, c.y, c.z, (float) u, (float) v, c.nx, c.ny, c.nz, null);
        }
        return new Face(mapped, sprite, face.shade, true);
    }
}
