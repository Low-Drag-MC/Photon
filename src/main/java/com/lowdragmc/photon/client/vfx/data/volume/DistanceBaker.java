package com.lowdragmc.photon.client.vfx.data.volume;

import com.lowdragmc.photon.client.gameobject.emitter.data.model.PhotonMesh;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.Arrays;
import java.util.HashMap;
import java.util.stream.IntStream;
import org.joml.Vector3f;
import org.joml.Vector3i;

public final class DistanceBaker {
    /** Triangles that are looked at one by one rather than split up further. */
    private static final int LEAF = 4;
    /** How many times its own size away a group of triangles is as good as a single one. */
    private static final float FAR = 2.3f;
    /** How many places a sheet goes on behind its front. */
    private static final float BEHIND = 2.5f;

    private final float[] corners;
    private final int[] order;
    // per node: its box; the triangles, or the first of its two children after them
    private final float[] boxes;
    private final int[] first;
    private final int[] count;
    // the same triangles from afar: their middle, how far they reach from it, and their areas' normals added up
    private final float[] middle;
    private final float[] reach;
    private final float[] normal;
    private int nodes;

    private DistanceBaker(PhotonMesh mesh) {
        this(corners(mesh));
    }

    /** @param corners x, y and z of each corner of each triangle */
    private DistanceBaker(float[] corners) {
        this.corners = corners;
        int triangles = corners.length / 9;
        order = new int[triangles];
        for (int i = 0; i < triangles; i++) order[i] = i;
        int most = Math.max(1, triangles * 2);
        boxes = new float[most * 6];
        first = new int[most];
        count = new int[most];
        middle = new float[most * 3];
        reach = new float[most];
        normal = new float[most * 3];
        nodes = 1;
        build(0, 0, triangles);
    }

    private static float[] corners(PhotonMesh mesh) {
        var geometry = mesh.geometry();
        var indices = mesh.indices();
        int triangles = 0;
        var corners = new float[mesh.triangleCount() * 9];
        for (int i = 0; i + 2 < indices.length; i += 3) {
            if (Math.max(indices[i], Math.max(indices[i + 1], indices[i + 2])) >= mesh.vertexCount()) continue;
            for (int c = 0; c < 3; c++) {
                System.arraycopy(geometry, PhotonMesh.geometryOffset(indices[i + c]), corners, triangles * 9 + c * 3, 3);
            }
            triangles++;
        }
        return triangles * 9 == corners.length ? corners : Arrays.copyOf(corners, triangles * 9);
    }

    static Volume bake(PhotonMesh mesh, int resolution, float shell) {
        var baker = new DistanceBaker(mesh);
        return baker.fill(resolution, shell, (x, y, z, stack) -> {
            float distance = baker.nearest(x, y, z, stack);
            return shell > 0 ? distance - shell : Math.abs(baker.winding(x, y, z, stack)) > 0.5 ? -distance : distance;
        });
    }

    /**
     * For things to land on: a closed mesh is solid, however thin it is, and one with an open edge a little thick behind
     * the side its triangles are counter-clockwise from.
     *
     * @param corners x, y and z of each corner of each triangle
     * @param resolution at least 16
     */
    public static Volume bakeSolid(float[] corners, int resolution) {
        var baker = new DistanceBaker(corners);
        if (baker.isClosed()) {
            var volume = baker.fill(resolution, 0, (x, y, z, stack) -> {
                float distance = baker.nearest(x, y, z, stack);
                return Math.abs(baker.winding(x, y, z, stack)) > 0.5 ? -distance : distance;
            });
            baker.thicken(volume);
            return new Volume(volume.width, volume.height, volume.depth, 1, volume.values, volume.min, volume.max);
        }
        var box = baker.boxes;
        float behind = BEHIND * Math.max(box[3] - box[0], Math.max(box[4] - box[1], box[5] - box[2])) / (resolution - 4 - 2 * BEHIND);
        return baker.fill(resolution, behind, (x, y, z, stack) -> {
            float distance = baker.nearest(x, y, z, stack);
            // right behind a sheet it is a half, less towards its edge, and below zero before it
            return baker.winding(x, y, z, stack) > 0.1 ? Math.max(-distance, distance - behind) : distance;
        });
    }

    private interface Distance {
        float at(float x, float y, float z, int[] stack);
    }

    /** @param margin of the box around the triangles */
    private Volume fill(int resolution, float margin, Distance distance) {
        var min = new Vector3f(boxes[0], boxes[1], boxes[2]).sub(margin, margin, margin);
        var max = new Vector3f(boxes[3], boxes[4], boxes[5]).add(margin, margin, margin);
        var size = new Vector3f(max).sub(min);
        // two places of room on each side, so that the surface has an outside everywhere
        float step = Math.max(Math.max(size.x, Math.max(size.y, size.z)) / (resolution - 4), 1e-5f);
        int width = places(size.x, step), height = places(size.y, step), depth = places(size.z, step);
        var middle = new Vector3f(min).add(max).mul(0.5f);
        var half = new Vector3f(width, height, depth).mul(step / 2);
        var from = middle.sub(half, new Vector3f());
        var values = new float[width * height * depth];
        IntStream.range(0, height * depth).parallel().forEach(row -> {
            var stack = new int[256];
            for (int x = 0; x < width; x++) {
                float px = from.x + (x + 0.5f) * step, py = from.y + (row % height + 0.5f) * step, pz = from.z + (row / height + 0.5f) * step;
                values[row * width + x] = distance.at(px, py, pz, stack);
            }
        });
        return new Volume(width, height, depth, 1, values, from, middle.add(half, new Vector3f()));
    }

    /** Whether each edge has as many triangles on one side as on the other, corners in nearly the same place being one. */
    private boolean isClosed() {
        double grid = 1e-5 * Math.max(1e-5, Math.max(boxes[3] - boxes[0], Math.max(boxes[4] - boxes[1], boxes[5] - boxes[2])));
        var places = new HashMap<Vector3i, Integer>();
        var numbers = new int[corners.length / 3];
        for (int i = 0; i < numbers.length; i++) {
            var place = new Vector3i((int) Math.round((corners[i * 3] - boxes[0]) / grid), (int) Math.round((corners[i * 3 + 1] - boxes[1]) / grid), (int) Math.round((corners[i * 3 + 2] - boxes[2]) / grid));
            numbers[i] = places.computeIfAbsent(place, any -> places.size());
        }
        var edges = new Long2IntOpenHashMap();
        for (int i = 0; i < numbers.length; i += 3) {
            for (int c = 0; c < 3; c++) {
                int a = numbers[i + c], b = numbers[i + (c + 1) % 3];
                if (a != b) edges.addTo((long) Math.min(a, b) << 32 | Math.max(a, b), a < b ? 1 : -1);
            }
        }
        for (int open : edges.values()) if (open != 0) return false;
        return numbers.length > 0;
    }

    /** What is so thin that it lies between two places would be missing, and with only one in it hardly there: it gets as thick as it takes. */
    private void thicken(Volume volume) {
        float step = (volume.max.x - volume.min.x) / volume.width;
        var values = volume.values;
        var before = values.clone();
        var steps = new int[]{1, volume.width, volume.width * volume.height};
        for (int z = 0; z < volume.depth; z++) {
            for (int y = 0; y < volume.height; y++) {
                for (int x = 0; x < volume.width; x++) {
                    int at = (z * volume.height + y) * volume.width + x;
                    if (Math.abs(before[at]) > step) continue;
                    for (int axis = 0; axis < 3; axis++) {
                        // there is room around everything, so what is close to it has one on either side
                        if ((axis == 0 ? x + 1 == volume.width : axis == 1 ? y + 1 == volume.height : z + 1 == volume.depth)) continue;
                        int next = at + steps[axis];
                        if (before[at] < 0) {
                            if (before[next] >= 0 && before[at - steps[axis]] >= 0) values[at] = Math.min(values[at], -step / 2);
                            continue;
                        }
                        if (before[next] < 0 || before[at] + before[next] > step * 1.001f) continue;
                        if (!isBetween(volume.min.x + (x + 0.5f) * step, volume.min.y + (y + 0.5f) * step, volume.min.z + (z + 0.5f) * step, axis, step)) continue;
                        float half = (before[at] - before[next]) / 2;
                        values[at] = Math.min(values[at], half - step / 4);
                        values[next] = Math.min(values[next], -half - step / 4);
                    }
                }
            }
        }
    }

    /** Whether a triangle is in the way from a place along an axis. */
    private boolean isBetween(float x, float y, float z, int axis, float length) {
        float[] from = {x, y, z};
        int b = (axis + 1) % 3, c = (axis + 2) % 3;
        var stack = new int[256];
        int depth = 0;
        stack[depth++] = 0;
        while (depth > 0) {
            int node = stack[--depth], box = node * 6;
            if (from[axis] > boxes[box + 3 + axis] || from[axis] + length < boxes[box + axis] || from[b] < boxes[box + b] || from[b] > boxes[box + 3 + b]
                    || from[c] < boxes[box + c] || from[c] > boxes[box + 3 + c]) continue;
            if (count[node] == 0 && nodes > 1) {
                stack[depth++] = first[node];
                stack[depth++] = first[node] + 1;
                continue;
            }
            for (int i = first[node]; i < first[node] + count[node]; i++) {
                int t = order[i] * 9;
                // how much of the triangle is on which side of the line, seen along it
                double u = side(t + 3, t + 6, from, b, c), v = side(t + 6, t, from, b, c), w = side(t, t + 3, from, b, c), all = u + v + w;
                if (all == 0 || !(u >= 0 && v >= 0 && w >= 0 || u <= 0 && v <= 0 && w <= 0)) continue;
                double met = (u * corners[t + axis] + v * corners[t + 3 + axis] + w * corners[t + 6 + axis]) / all - from[axis];
                if (met >= 0 && met <= length) return true;
            }
        }
        return false;
    }

    private double side(int p, int q, float[] from, int b, int c) {
        double pb = (double) corners[p + b] - from[b], pc = (double) corners[p + c] - from[c], qb = (double) corners[q + b] - from[b], qc = (double) corners[q + c] - from[c];
        return pb * qc - pc * qb;
    }

    private static int places(float size, float step) {
        return Math.max(1, (int) Math.ceil(size / step - 1e-3f)) + 4;
    }

    private void build(int node, int from, int to) {
        float[] lo = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE}, hi = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        double area = 0;
        var center = new double[3];
        var facing = new double[3];
        for (int i = from; i < to; i++) {
            int t = order[i] * 9;
            for (int c = 0; c < 9; c++) {
                lo[c % 3] = Math.min(lo[c % 3], corners[t + c]);
                hi[c % 3] = Math.max(hi[c % 3], corners[t + c]);
            }
            double ux = corners[t + 3] - corners[t], uy = corners[t + 4] - corners[t + 1], uz = corners[t + 5] - corners[t + 2];
            double vx = corners[t + 6] - corners[t], vy = corners[t + 7] - corners[t + 1], vz = corners[t + 8] - corners[t + 2];
            double nx = (uy * vz - uz * vy) / 2, ny = (uz * vx - ux * vz) / 2, nz = (ux * vy - uy * vx) / 2;
            double own = Math.sqrt(nx * nx + ny * ny + nz * nz);
            area += own;
            facing[0] += nx;
            facing[1] += ny;
            facing[2] += nz;
            for (int a = 0; a < 3; a++) center[a] += own * (corners[t + a] + corners[t + 3 + a] + corners[t + 6 + a]) / 3;
        }
        double far = 0;
        for (int a = 0; a < 3; a++) {
            boxes[node * 6 + a] = to > from ? lo[a] : 0;
            boxes[node * 6 + 3 + a] = to > from ? hi[a] : 0;
            double m = area > 0 ? center[a] / area : (lo[a] + hi[a]) / 2.0;
            middle[node * 3 + a] = (float) m;
            normal[node * 3 + a] = (float) facing[a];
            double side = Math.max(m - lo[a], hi[a] - m);
            far += side * side;
        }
        reach[node] = (float) Math.sqrt(far);
        if (to - from <= LEAF) {
            first[node] = from;
            count[node] = to - from;
            return;
        }
        int axis = hi[0] - lo[0] > hi[1] - lo[1] ? hi[0] - lo[0] > hi[2] - lo[2] ? 0 : 2 : hi[1] - lo[1] > hi[2] - lo[2] ? 1 : 2;
        float split = (lo[axis] + hi[axis]) * 1.5f;
        int half = from;
        for (int i = from; i < to; i++) {
            int t = order[i] * 9;
            if (corners[t + axis] + corners[t + 3 + axis] + corners[t + 6 + axis] < split) {
                int swap = order[i];
                order[i] = order[half];
                order[half++] = swap;
            }
        }
        if (half == from || half == to) half = (from + to) / 2;
        int child = nodes;
        nodes += 2;
        first[node] = child;
        count[node] = 0;
        build(child, from, half);
        build(child + 1, half, to);
    }

    private float boxDistance(int node, float x, float y, float z) {
        int b = node * 6;
        float dx = Math.max(0, Math.max(boxes[b] - x, x - boxes[b + 3]));
        float dy = Math.max(0, Math.max(boxes[b + 1] - y, y - boxes[b + 4]));
        float dz = Math.max(0, Math.max(boxes[b + 2] - z, z - boxes[b + 5]));
        return dx * dx + dy * dy + dz * dz;
    }

    /** The distance to the closest triangle. */
    private float nearest(float x, float y, float z, int[] stack) {
        float best = Float.MAX_VALUE;
        int depth = 0;
        stack[depth++] = 0;
        while (depth > 0) {
            int node = stack[--depth];
            if (boxDistance(node, x, y, z) >= best) continue;
            if (count[node] > 0 || nodes == 1) {
                for (int i = first[node]; i < first[node] + count[node]; i++) best = Math.min(best, triangle(order[i] * 9, x, y, z));
                continue;
            }
            int near = first[node], other = near + 1;
            if (boxDistance(near, x, y, z) > boxDistance(other, x, y, z)) {
                near = other;
                other = first[node];
            }
            stack[depth++] = other;
            stack[depth++] = near;
        }
        return (float) Math.sqrt(best);
    }

    /** The square of the distance to one triangle. */
    private float triangle(int t, float x, float y, float z) {
        var c = corners;
        float abx = c[t + 3] - c[t], aby = c[t + 4] - c[t + 1], abz = c[t + 5] - c[t + 2];
        float acx = c[t + 6] - c[t], acy = c[t + 7] - c[t + 1], acz = c[t + 8] - c[t + 2];
        float apx = x - c[t], apy = y - c[t + 1], apz = z - c[t + 2];
        float d1 = abx * apx + aby * apy + abz * apz, d2 = acx * apx + acy * apy + acz * apz;
        if (d1 <= 0 && d2 <= 0) return apx * apx + apy * apy + apz * apz;
        float bpx = x - c[t + 3], bpy = y - c[t + 4], bpz = z - c[t + 5];
        float d3 = abx * bpx + aby * bpy + abz * bpz, d4 = acx * bpx + acy * bpy + acz * bpz;
        if (d3 >= 0 && d4 <= d3) return bpx * bpx + bpy * bpy + bpz * bpz;
        float cpx = x - c[t + 6], cpy = y - c[t + 7], cpz = z - c[t + 8];
        float d5 = abx * cpx + aby * cpy + abz * cpz, d6 = acx * cpx + acy * cpy + acz * cpz;
        if (d6 >= 0 && d5 <= d6) return cpx * cpx + cpy * cpy + cpz * cpz;
        float v = 0, w = 0;
        float vc = d1 * d4 - d3 * d2, vb = d5 * d2 - d1 * d6, va = d3 * d6 - d5 * d4;
        if (vc <= 0 && d1 >= 0 && d3 <= 0) {
            v = d1 - d3 > 0 ? d1 / (d1 - d3) : 0;
        } else if (vb <= 0 && d2 >= 0 && d6 <= 0) {
            w = d2 - d6 > 0 ? d2 / (d2 - d6) : 0;
        } else if (va <= 0 && d4 - d3 >= 0 && d5 - d6 >= 0) {
            float all = d4 - d3 + d5 - d6;
            w = all > 0 ? (d4 - d3) / all : 0;
            v = 1 - w;
        } else {
            float all = va + vb + vc;
            v = vb / all;
            w = vc / all;
        }
        float dx = apx - abx * v - acx * w, dy = apy - aby * v - acy * w, dz = apz - abz * v - acz * w;
        return dx * dx + dy * dy + dz * dz;
    }

    /** How often the mesh goes around a place. Holes and doubled faces only blur it, where counting sides would break. */
    private double winding(float x, float y, float z, int[] stack) {
        double sum = 0;
        int depth = 0;
        stack[depth++] = 0;
        while (depth > 0) {
            int node = stack[--depth];
            double dx = middle[node * 3] - x, dy = middle[node * 3 + 1] - y, dz = middle[node * 3 + 2] - z;
            double far = dx * dx + dy * dy + dz * dz;
            if (far > (double) FAR * FAR * reach[node] * reach[node] && far > 0) {
                sum += (dx * normal[node * 3] + dy * normal[node * 3 + 1] + dz * normal[node * 3 + 2]) / (far * Math.sqrt(far));
            } else if (count[node] > 0 || nodes == 1) {
                for (int i = first[node]; i < first[node] + count[node]; i++) sum += solidAngle(order[i] * 9, x, y, z);
            } else {
                stack[depth++] = first[node];
                stack[depth++] = first[node] + 1;
            }
        }
        return sum / (4 * Math.PI);
    }

    private double solidAngle(int t, float x, float y, float z) {
        double ax = corners[t] - x, ay = corners[t + 1] - y, az = corners[t + 2] - z;
        double bx = corners[t + 3] - x, by = corners[t + 4] - y, bz = corners[t + 5] - z;
        double cx = corners[t + 6] - x, cy = corners[t + 7] - y, cz = corners[t + 8] - z;
        double a = Math.sqrt(ax * ax + ay * ay + az * az), b = Math.sqrt(bx * bx + by * by + bz * bz), c = Math.sqrt(cx * cx + cy * cy + cz * cz);
        double volume = ax * (by * cz - bz * cy) + ay * (bz * cx - bx * cz) + az * (bx * cy - by * cx);
        double rest = a * b * c + (ax * bx + ay * by + az * bz) * c + (bx * cx + by * cy + bz * cz) * a + (cx * ax + cy * ay + cz * az) * b;
        return 2 * Math.atan2(volume, rest);
    }
}
