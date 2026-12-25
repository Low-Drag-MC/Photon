package com.lowdragmc.photon.client.gameobject.emitter.data.model;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A tiny standalone Wavefront <b>.obj</b> parser — vertex positions, UVs and normals, everything
 * else defaulted (no MTL; textures come from the material system). NeoForge's {@code ObjLoader}
 * is wired to the resource-pack/atlas pipeline and can't produce raw runtime geometry, hence this.
 * Handles {@code v}/{@code vt}/{@code vn}, the {@code v} / {@code v/vt} / {@code v//vn} /
 * {@code v/vt/vn} face forms, negative (relative) indices, multiple {@code o}/{@code g} objects
 * (OBJ indices are global, so all merge into one mesh), and <b>ear-clips</b> n-gon faces
 * (concave-safe, with a fan fallback). Missing UVs default to {@code (0,0)}; missing normals are
 * computed per face (Newell's method). Positions are used <b>raw</b> (no centering/scaling), so
 * size/origin are exactly what the author modelled. UV's V axis is optionally flipped
 * ({@code flipV}) since OBJ's bottom-left UV origin is upside-down relative to the MC sampler.
 */
@OnlyIn(Dist.CLIENT)
public final class ObjMeshParser {

    private ObjMeshParser() {
    }

    public static PhotonMesh parse(InputStream in, boolean flipV) throws IOException {
        return parseText(new String(in.readAllBytes(), StandardCharsets.UTF_8), flipV);
    }

    /**
     * One welded vertex; the {@code v/vt/vn} triplet is OBJ's own indexing, so this needs no tolerance.
     *
     * <p>⚠️ {@code normal} is the resolved normal's identity, not the {@code vn} index: a corner with no
     * {@code vn} takes its face's polygon normal, so those carry {@code -(face + 2)}.</p>
     */
    private record VertexKey(int position, int uv, int normal) {
    }

    /** Parse OBJ text into an indexed triangle mesh. Package-visible for tests. */
    static PhotonMesh parseText(String text, boolean flipV) {
        List<float[]> positions = new ArrayList<>();
        List<float[]> uvs = new ArrayList<>();
        List<float[]> normals = new ArrayList<>();
        List<int[]> faceVerts = new ArrayList<>(); // reused per face: {posIdx, uvIdx, nrmIdx} (0-based, -1 = none)
        Map<VertexKey, Integer> welded = new HashMap<>();
        var builder = new PhotonMesh.Builder();
        int face = 0;

        var line = new LineReader(text);
        while (line.next()) {
            if (line.is("v")) {
                if (line.count() >= 4) positions.add(new float[]{line.number(1), line.number(2), line.number(3)});
            } else if (line.is("vt")) {
                uvs.add(new float[]{line.number(1), line.number(2)});
            } else if (line.is("vn")) {
                if (line.count() >= 4) normals.add(new float[]{line.number(1), line.number(2), line.number(3)});
            } else if (line.is("f")) {
                faceVerts.clear();
                for (int i = 1; i < line.count(); i++) {
                    int[] ref = line.corner(i, positions.size(), uvs.size(), normals.size());
                    if (ref != null) faceVerts.add(ref);
                }
                triangulate(faceVerts, positions, uvs, normals, flipV, builder, welded, face++);
            }
        }
        return builder.build();
    }

    /** Triangulate one (already-resolved) face via ear-clipping; fan fallback if it fails. */
    private static void triangulate(List<int[]> face, List<float[]> positions, List<float[]> uvs,
                                    List<float[]> normals, boolean flipV, PhotonMesh.Builder builder,
                                    Map<VertexKey, Integer> welded, int faceIndex) {
        int n = face.size();
        if (n < 3) return;
        float[][] p = new float[n][];
        for (int i = 0; i < n; i++) {
            p[i] = pos(positions, face.get(i)[0]);
            if (p[i] == null) return; // invalid face — skip whole face
        }
        float[] polyN = polygonNormal(p);
        // before any triangulation: the polygon normal has to exist before a vn-less corner is keyed
        int[] v = new int[n];
        for (int i = 0; i < n; i++) {
            v[i] = weld(builder, welded, face.get(i), p[i], uvs, normals, flipV, polyN, faceIndex);
        }
        if (n == 3) {
            builder.triangle(v[0], v[1], v[2]);
            return;
        }
        // ⚠️ convex only: Builder.quad splits on the a-c diagonal, which for a reflex corner at a
        // or c lies outside the polygon
        if (n == 4 && isConvex(p, polyN)) {
            builder.quad(v[0], v[1], v[2], v[3]);
            return;
        }
        int[] order = earClip(p, polyN);
        if (order == null) { // degenerate / self-intersecting — fall back to a simple fan
            for (int i = 1; i + 1 < n; i++) builder.triangle(v[0], v[i], v[i + 1]);
            return;
        }
        for (int i = 0; i + 2 < order.length; i += 3) {
            builder.triangle(v[order[i]], v[order[i + 1]], v[order[i + 2]]);
        }
    }

    /** The welded index of one face corner, adding the vertex on first sight. */
    private static int weld(PhotonMesh.Builder builder, Map<VertexKey, Integer> welded, int[] corner,
                            float[] p, List<float[]> uvs, List<float[]> normals, boolean flipV,
                            float[] polyN, int faceIndex) {
        int vn = corner[2];
        var key = new VertexKey(corner[0], corner[1], vn >= 0 && vn < normals.size() ? vn : -(faceIndex + 2));
        var existing = welded.get(key);
        if (existing != null) {
            return existing;
        }
        float[] uv = uvOf(corner[1], uvs, flipV);
        float[] n = normal(normals, vn, polyN);
        int index = builder.vertex(p[0], p[1], p[2], uv[0], uv[1], n[0], n[1], n[2], 1f);
        welded.put(key, index);
        return index;
    }

    /** Whether the polygon turns the same way at every corner, measured against its plane normal. */
    private static boolean isConvex(float[][] p, float[] normal) {
        int n = p.length;
        int sign = 0;
        for (int i = 0; i < n; i++) {
            float[] prev = p[(i + n - 1) % n], cur = p[i], next = p[(i + 1) % n];
            float ax = cur[0] - prev[0], ay = cur[1] - prev[1], az = cur[2] - prev[2];
            float bx = next[0] - cur[0], by = next[1] - cur[1], bz = next[2] - cur[2];
            float turn = (ay * bz - az * by) * normal[0]
                    + (az * bx - ax * bz) * normal[1]
                    + (ax * by - ay * bx) * normal[2];
            if (Math.abs(turn) < 1.0e-9f) continue;
            int s = turn < 0f ? -1 : 1;
            if (sign == 0) sign = s;
            else if (sign != s) return false;
        }
        return true;
    }

    // ---- ear clipping (3D polygon projected onto its best-fit plane) -------------------------

    /**
     * Ear-clip a planar polygon into triangles. Returns triangle corner indices (3 per triangle, into
     * {@code 0..n-1}), or {@code null} if no valid ear decomposition is found (caller falls back to a fan).
     */
    private static int[] earClip(float[][] p, float[] normal) {
        int n = p.length;
        // 2D basis in the polygon plane.
        float[] axis = Math.abs(normal[0]) > 0.9f ? new float[]{0f, 1f, 0f} : new float[]{1f, 0f, 0f};
        float[] u = normalize(cross(axis, normal));
        float[] v = cross(normal, u); // unit (normal ⟂ u, both unit)
        float[] x = new float[n], y = new float[n];
        for (int i = 0; i < n; i++) {
            x[i] = dot(p[i], u);
            y[i] = dot(p[i], v);
        }
        // Work on an index list wound CCW (positive signed area) so a convex corner has a positive cross.
        double area = 0;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            area += (double) x[i] * y[j] - (double) x[j] * y[i];
        }
        List<Integer> idx = new ArrayList<>(n);
        if (area < 0) for (int i = n - 1; i >= 0; i--) idx.add(i);
        else for (int i = 0; i < n; i++) idx.add(i);

        int[] out = new int[(n - 2) * 3];
        int oi = 0;
        int guard = 0;
        while (idx.size() > 3) {
            if (guard++ > n * n) return null; // no progress — bail to fan
            boolean clipped = false;
            int m = idx.size();
            for (int a = 0; a < m; a++) {
                int ia = idx.get((a + m - 1) % m), ib = idx.get(a), ic = idx.get((a + 1) % m);
                if (isEar(x, y, idx, ia, ib, ic)) {
                    out[oi++] = ia;
                    out[oi++] = ib;
                    out[oi++] = ic;
                    idx.remove(a);
                    clipped = true;
                    break;
                }
            }
            if (!clipped) return null;
        }
        out[oi++] = idx.get(0);
        out[oi++] = idx.get(1);
        out[oi] = idx.get(2);
        return out;
    }

    /** True if triangle (ia,ib,ic) is a convex corner of the CCW polygon containing no other vertex. */
    private static boolean isEar(float[] x, float[] y, List<Integer> idx, int ia, int ib, int ic) {
        double cross = (double) (x[ib] - x[ia]) * (y[ic] - y[ia]) - (double) (y[ib] - y[ia]) * (x[ic] - x[ia]);
        if (cross <= 0) return false; // reflex or degenerate corner
        for (int k : idx) {
            if (k == ia || k == ib || k == ic) continue;
            if (pointInTriangle(x[k], y[k], x[ia], y[ia], x[ib], y[ib], x[ic], y[ic])) return false;
        }
        return true;
    }

    private static boolean pointInTriangle(float px, float py, float ax, float ay,
                                           float bx, float by, float cx, float cy) {
        double d1 = sign(px, py, ax, ay, bx, by);
        double d2 = sign(px, py, bx, by, cx, cy);
        double d3 = sign(px, py, cx, cy, ax, ay);
        boolean neg = d1 < 0 || d2 < 0 || d3 < 0;
        boolean pos = d1 > 0 || d2 > 0 || d3 > 0;
        return !(neg && pos); // all same sign (allowing on-edge) → inside
    }

    private static double sign(float px, float py, float ax, float ay, float bx, float by) {
        return (double) (px - bx) * (ay - by) - (double) (ax - bx) * (py - by);
    }

    /** Newell's-method normal of a polygon (normalized; {@code +Z} for a degenerate polygon). */
    private static float[] polygonNormal(float[][] p) {
        float nx = 0, ny = 0, nz = 0;
        for (int i = 0; i < p.length; i++) {
            float[] cur = p[i], nxt = p[(i + 1) % p.length];
            nx += (cur[1] - nxt[1]) * (cur[2] + nxt[2]);
            ny += (cur[2] - nxt[2]) * (cur[0] + nxt[0]);
            nz += (cur[0] - nxt[0]) * (cur[1] + nxt[1]);
        }
        float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (len < 1.0e-6f) return new float[]{0f, 0f, 1f};
        return new float[]{nx / len, ny / len, nz / len};
    }

    private static float[] cross(float[] a, float[] b) {
        return new float[]{
                a[1] * b[2] - a[2] * b[1],
                a[2] * b[0] - a[0] * b[2],
                a[0] * b[1] - a[1] * b[0]};
    }

    private static float dot(float[] a, float[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    private static float[] normalize(float[] a) {
        float len = (float) Math.sqrt(dot(a, a));
        if (len < 1.0e-6f) return new float[]{1f, 0f, 0f};
        return new float[]{a[0] / len, a[1] / len, a[2] / len};
    }

    private static float[] pos(List<float[]> positions, int i) {
        return (i >= 0 && i < positions.size()) ? positions.get(i) : null;
    }

    private static float[] uvOf(int i, List<float[]> uvs, boolean flipV) {
        float[] uv = (i >= 0 && i < uvs.size()) ? uvs.get(i) : new float[]{0f, 0f};
        return flipV ? new float[]{uv[0], 1f - uv[1]} : uv;
    }

    private static float[] normal(List<float[]> normals, int i, float[] fallback) {
        return (i >= 0 && i < normals.size()) ? normals.get(i) : fallback;
    }

    // ---- reading -----------------------------------------------------------------------------

    /** Reads the text a line at a time into the bounds of its words; a model has too many for a string each. */
    private static final class LineReader {
        private static final double[] POWERS_OF_TEN = {1e0, 1e1, 1e2, 1e3, 1e4, 1e5, 1e6, 1e7, 1e8, 1e9,
                1e10, 1e11, 1e12, 1e13, 1e14, 1e15};

        private final String text;
        private int next;
        /** Start and end of each word. */
        private int[] words = new int[16];
        private int count;

        private LineReader(String text) {
            this.text = text;
        }

        /** Moves to the next line that isn't blank or a comment. */
        private boolean next() {
            int length = text.length();
            while (next < length) {
                int end = text.indexOf('\n', next);
                if (end < 0) end = length;
                int i = next;
                next = end + 1;
                count = 0;
                while (true) {
                    while (i < end && text.charAt(i) <= ' ') i++;
                    if (i == end) break;
                    if (count * 2 == words.length) words = Arrays.copyOf(words, words.length * 2);
                    words[count * 2] = i;
                    while (i < end && text.charAt(i) > ' ') i++;
                    words[count++ * 2 + 1] = i;
                }
                if (count > 0 && text.charAt(words[0]) != '#') return true;
            }
            return false;
        }

        /** Words on the line, the keyword included. */
        private int count() {
            return count;
        }

        private boolean is(String keyword) {
            return words[1] - words[0] == keyword.length() && text.startsWith(keyword, words[0]);
        }

        /** The number at a word, or 0 past the end of the line. */
        private float number(int word) {
            if (word >= count) return 0f;
            int start = words[word * 2], end = words[word * 2 + 1];
            int i = start;
            boolean negative = text.charAt(i) == '-';
            if (negative || text.charAt(i) == '+') i++;
            long digits = 0;
            int read = 0, decimals = 0;
            boolean point = false;
            for (; i < end; i++) {
                char c = text.charAt(i);
                if (c >= '0' && c <= '9') {
                    digits = digits * 10 + (c - '0');
                    read++;
                    if (point) decimals++;
                } else if (c == '.' && !point) {
                    point = true;
                } else {
                    break;
                }
            }
            // up to 15 digits are exact in a double, and so is the power of ten: one rounding, then the float's
            if (i == end && read > 0 && read <= 15) {
                double value = digits / POWERS_OF_TEN[decimals];
                boolean halfway = (Double.doubleToRawLongBits(value) & 0x1FFFFFFFL) == 0x10000000L;
                if (!halfway && (value == 0 || value >= Float.MIN_NORMAL)) {
                    return (float) (negative ? -value : value);
                }
            }
            return Float.parseFloat(text.substring(start, end));
        }

        /** A {@code v[/vt[/vn]]} face corner as 0-based indices ({@code -1} = absent), or {@code null} if invalid. */
        private int @Nullable [] corner(int word, int positions, int uvs, int normals) {
            int end = words[word * 2 + 1];
            int first = slash(words[word * 2], end);
            int position = index(words[word * 2], first, positions);
            if (position < 0) return null;
            int second = slash(first + 1, end);
            return new int[]{position, index(first + 1, second, uvs), index(second + 1, slash(second + 1, end), normals)};
        }

        private int slash(int from, int end) {
            while (from < end && text.charAt(from) != '/') from++;
            return Math.min(from, end);
        }

        /** OBJ index (1-based, negatives relative to the end) → 0-based, or {@code -1} if blank / out of range. */
        private int index(int start, int end, int count) {
            if (start >= end) return -1;
            char sign = text.charAt(start);
            int i = sign == '-' || sign == '+' ? start + 1 : start;
            if (i == end) return -1;
            long value = 0;
            for (; i < end; i++) {
                int digit = text.charAt(i) - '0';
                if (digit < 0 || digit > 9) return -1;
                value = Math.min(value * 10 + digit, Integer.MAX_VALUE);
            }
            long zero = sign == '-' ? count - value : value - 1;
            return zero >= 0 && zero < count ? (int) zero : -1;
        }
    }
}
