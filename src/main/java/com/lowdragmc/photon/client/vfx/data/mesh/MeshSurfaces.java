package com.lowdragmc.photon.client.vfx.data.mesh;

import com.google.common.collect.MapMaker;
import com.lowdragmc.photon.client.AutoCloseCleaner;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.PhotonMesh;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.gpu.GpuSlice;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Map;
import java.util.Objects;
import org.joml.Vector3f;

/**
 * Meshes the way kernels pick points of them, each in GPU memory once. In words: a header; the parts, the first being
 * all of it; six per vertex for where it is and its normal; three for its uv and colour; four per triangle, its
 * corners and what share of the surface is in it and those before; three per edge likewise; the vertices of each part.
 */
final class MeshSurfaces {
    static final int HEADER_WORDS = 8;
    private static final int PART_WORDS = 6;
    static final int GEOMETRY_WORDS = PhotonMesh.FLOATS_PER_GEOMETRY;

    // by identity: a mesh that was loaded again is another one
    private static final Map<PhotonMesh, GpuBuffer> BUFFERS = new MapMaker().weakKeys().makeMap();

    private MeshSurfaces() {
    }

    /** The words {@link PhotonMesh#geometry} takes up, in bytes. */
    static GpuSlice geometry(GpuBuffer buffer, PhotonMesh mesh) {
        return buffer.slice(4L * (HEADER_WORDS + (parts(mesh) + 1) * PART_WORDS), 4L * mesh.geometry().length);
    }

    /** The mesh as it was built, whatever pose it is in. */
    static GpuBuffer of(PhotonMesh topology, CommandList commands) {
        var known = BUFFERS.get(topology);
        if (known != null) return known;
        var words = describe(topology);
        var buffer = Objects.requireNonNull(GpuDevice.get()).createBuffer("vfx mesh", words.length * 4L);
        var bytes = ByteBuffer.allocateDirect(words.length * 4).order(ByteOrder.nativeOrder());
        bytes.asIntBuffer().put(words);
        commands.upload(buffer.all(), bytes);
        BUFFERS.put(topology, buffer);
        AutoCloseCleaner.registerRenderThread(topology, buffer);
        return buffer;
    }

    private static int parts(PhotonMesh mesh) {
        return Math.max(1, mesh.submeshCount());
    }

    private static int[] describe(PhotonMesh mesh) {
        int vertices = mesh.vertexCount(), triangles = mesh.triangleCount(), parts = parts(mesh);
        var geometry = mesh.geometry();
        var indices = mesh.indices();
        var ranges = new int[(parts + 1) * PART_WORDS];
        var corners = new Shares(3, triangles);
        var edges = new Shares(2, triangles * 3);
        var list = new int[Math.max(vertices, 1) * 2];
        int listed = 0;
        for (int part = 0; part < parts; part++) {
            int from = mesh.submeshCount() > 1 ? mesh.submeshIndexStart(part) : 0;
            int to = mesh.submeshCount() > 1 ? mesh.submeshIndexEnd(part) : triangles * 3;
            int at = (part + 1) * PART_WORDS;
            ranges[at] = corners.count;
            ranges[at + 2] = edges.count;
            ranges[at + 4] = listed;
            var seen = new LongOpenHashSet();
            var used = new BitSet(vertices);
            for (int i = from; i + 2 < to; i += 3) {
                int a = indices[i], b = indices[i + 1], c = indices[i + 2];
                if (Math.max(a, Math.max(b, c)) >= vertices) continue;
                corners.add(area(geometry, a, b, c), a, b, c);
                edge(edges, seen, geometry, a, b);
                edge(edges, seen, geometry, b, c);
                edge(edges, seen, geometry, c, a);
                used.set(a);
                used.set(b);
                used.set(c);
            }
            if (list.length < listed + used.cardinality()) list = Arrays.copyOf(list, (listed + used.cardinality()) * 2);
            for (int v = used.nextSetBit(0); v >= 0; v = used.nextSetBit(v + 1)) list[listed++] = v;
            ranges[at + 1] = corners.count;
            ranges[at + 3] = edges.count;
            ranges[at + 5] = listed;
        }
        ranges[1] = corners.count;
        ranges[3] = edges.count;
        ranges[5] = listed;

        int attributesAt = ranges.length + geometry.length;
        int trianglesAt = attributesAt + vertices * 3;
        int edgesAt = trianglesAt + corners.count * 4;
        int listAt = edgesAt + edges.count * 3;
        var words = new int[HEADER_WORDS + listAt + Math.max(listed, 1)];
        words[0] = vertices;
        words[1] = parts;
        words[2] = ranges.length;
        words[3] = attributesAt;
        words[4] = trianglesAt;
        words[5] = edgesAt;
        words[6] = listAt;
        System.arraycopy(ranges, 0, words, HEADER_WORDS, ranges.length);
        for (int i = 0; i < geometry.length; i++) {
            words[HEADER_WORDS + ranges.length + i] = Float.floatToRawIntBits(geometry[i]);
        }
        var attributes = mesh.attributes();
        var colors = mesh.vertexColors();
        for (int v = 0; v < vertices; v++) {
            int at = HEADER_WORDS + attributesAt + v * 3;
            words[at] = Float.floatToRawIntBits(attributes[v * PhotonMesh.FLOATS_PER_ATTRIBUTE]);
            words[at + 1] = Float.floatToRawIntBits(attributes[v * PhotonMesh.FLOATS_PER_ATTRIBUTE + 1]);
            words[at + 2] = colors == null ? -1 : packed(colors, v * PhotonMesh.FLOATS_PER_COLOR);
        }
        corners.write(words, HEADER_WORDS + trianglesAt);
        edges.write(words, HEADER_WORDS + edgesAt);
        System.arraycopy(list, 0, words, HEADER_WORDS + listAt, listed);
        return words;
    }

    private static int packed(float[] colors, int at) {
        int packed = 0;
        for (int i = 0; i < 4; i++) {
            packed |= Math.round(Math.clamp(colors[at + i], 0f, 1f) * 255) << i * 8;
        }
        return packed;
    }

    private static void edge(Shares edges, LongOpenHashSet seen, float[] geometry, int a, int b) {
        if (seen.add((long) Math.min(a, b) << 32 | Math.max(a, b))) edges.add(point(geometry, a).distance(point(geometry, b)), a, b);
    }

    private static double area(float[] geometry, int a, int b, int c) {
        var from = point(geometry, a);
        return point(geometry, b).sub(from).cross(point(geometry, c).sub(from)).length() / 2;
    }

    private static Vector3f point(float[] geometry, int vertex) {
        int at = PhotonMesh.geometryOffset(vertex);
        return new Vector3f(geometry[at], geometry[at + 1], geometry[at + 2]);
    }

    /** Things of different size, each with how much of the whole it and those before it are. */
    private static final class Shares {
        private final int corners;
        private final int[] indices;
        private final double[] sum;
        private int count;

        private Shares(int corners, int most) {
            this.corners = corners;
            this.indices = new int[corners * most];
            this.sum = new double[most];
        }

        private void add(double size, int... vertices) {
            System.arraycopy(vertices, 0, indices, count * corners, corners);
            sum[count] = (count == 0 ? 0 : sum[count - 1]) + size;
            count++;
        }

        private void write(int[] words, int at) {
            double all = count == 0 ? 0 : sum[count - 1];
            for (int i = 0; i < count; i++) {
                System.arraycopy(indices, i * corners, words, at, corners);
                at += corners;
                // one without any size still has places to pick
                words[at++] = Float.floatToRawIntBits((float) (all > 0 ? sum[i] / all : (i + 1.0) / count));
            }
        }
    }
}
