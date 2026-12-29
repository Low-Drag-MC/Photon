package com.lowdragmc.photon.client.vfx.data.mesh;

import com.google.common.collect.MapMaker;
import com.lowdragmc.photon.client.AutoCloseCleaner;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.PhotonMesh;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.TextureLayer;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.gpu.GpuSlice;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.IntFunction;
import net.minecraft.client.renderer.texture.TextureAtlas;
import org.joml.Vector3f;

/**
 * Meshes the way kernels pick points of them, each in GPU memory once. In words: a header; the parts, the first being
 * all of it; six per vertex for where it is and its normal; four for its uv, its colour and the tile of its texture;
 * four per triangle, its corners and what share of the surface is in it and those before; three per edge likewise; the
 * vertices of each part; the texels of each part, when they are taken together each with how many each way; the {@link SurfaceTexels tiles} and their colours.
 */
final class MeshSurfaces {
    static final int HEADER_WORDS = 24;
    /** In the header: two corners of the box around it and what it counts from, with a word to spare after each. */
    private static final int BOUNDS_WORD = 12;
    private static final int PART_WORDS = 8;
    private static final int ATTRIBUTE_WORDS = 4;

    private static final List<TextureLayer> BLOCKS = List.of(new TextureLayer(TextureAtlas.LOCATION_BLOCKS, -1));

    // by identity: a mesh that was loaded again is another one
    private static final Map<PhotonMesh, Map<Integer, GpuBuffer>> BUFFERS = new MapMaker().weakKeys().makeMap();

    private MeshSurfaces() {
    }

    /** Has the mesh in {@code buffer} be where {@code geometry} says, as {@link PhotonMesh#geometry()} would, counted from {@code from}. */
    static void pose(CommandList commands, GpuBuffer buffer, PhotonMesh mesh, float[] geometry, Vector3f from) {
        if (geometry.length == 0) return;
        var data = ByteBuffer.allocateDirect(geometry.length * 4).order(ByteOrder.nativeOrder());
        data.asFloatBuffer().put(geometry);
        commands.upload(geometry(buffer, mesh), data);
        var bounds = ByteBuffer.allocateDirect(12 * 4).order(ByteOrder.nativeOrder());
        for (float edge : bounds(geometry)) bounds.putFloat(edge);
        bounds.putFloat(from.x).putFloat(from.y).putFloat(from.z).putFloat(0);
        commands.upload(buffer.slice(BOUNDS_WORD * 4L, 12 * 4), bounds.flip());
    }

    private static float[] bounds(float[] geometry) {
        if (geometry.length == 0) return new float[8];
        var low = new Vector3f(Float.MAX_VALUE);
        var high = new Vector3f(-Float.MAX_VALUE);
        var at = new Vector3f();
        for (int i = 0; i < geometry.length; i += PhotonMesh.FLOATS_PER_GEOMETRY) {
            at.set(geometry[i], geometry[i + 1], geometry[i + 2]);
            low.min(at);
            high.max(at);
        }
        return new float[]{low.x, low.y, low.z, 0, high.x, high.y, high.z, 0};
    }

    static GpuSlice geometry(GpuBuffer buffer, PhotonMesh mesh) {
        return buffer.slice(4L * (HEADER_WORDS + (parts(mesh) + 1) * PART_WORDS), 4L * mesh.geometry().length);
    }

    /**
     * The mesh as it was built, whatever pose it is in.
     *
     * @param blocks whether it is textured with blocks and items
     */
    static GpuBuffer of(PhotonMesh topology, boolean blocks, int across, CommandList commands) {
        var known = BUFFERS.computeIfAbsent(topology, mesh -> new HashMap<>());
        if (known.containsKey(across)) return known.get(across);
        var buffer = create(topology, part -> blocks ? BLOCKS : List.of(), across, commands);
        known.put(across, buffer);
        AutoCloseCleaner.registerRenderThread(topology, buffer);
        return buffer;
    }

    /** @param textures of each part, the lowest first */
    static GpuBuffer create(PhotonMesh mesh, IntFunction<List<TextureLayer>> textures, int across, CommandList commands) {
        var texels = new SurfaceTexels(across);
        var words = describe(mesh, textures, texels);
        var buffer = Objects.requireNonNull(GpuDevice.get()).createBuffer("vfx mesh", (words.length + texels.texels()) * 4L);
        var bytes = ByteBuffer.allocateDirect(words.length * 4).order(ByteOrder.nativeOrder());
        bytes.asIntBuffer().put(words);
        commands.upload(buffer.slice(0, words.length * 4L), bytes);
        texels.copy(commands, buffer, words.length);
        return buffer;
    }

    private static int parts(PhotonMesh mesh) {
        return Math.max(1, mesh.submeshCount());
    }

    private static int[] describe(PhotonMesh mesh, IntFunction<List<TextureLayer>> textures, SurfaceTexels texels) {
        int vertices = mesh.vertexCount(), triangles = mesh.triangleCount(), parts = parts(mesh);
        var geometry = mesh.geometry();
        var indices = mesh.indices();
        var ranges = new int[(parts + 1) * PART_WORDS];
        var corners = new Shares(3, triangles);
        var edges = new Shares(2, triangles * 3);
        var list = new int[Math.max(vertices, 1) * 2];
        var tiles = new int[vertices];
        int listed = 0;
        var texelList = new IntArrayList();
        var sizes = new IntArrayList();
        var ends = new int[parts];
        for (int part = 0; part < parts; part++) {
            int from = mesh.submeshCount() > 1 ? mesh.submeshIndexStart(part) : 0;
            int to = mesh.submeshCount() > 1 ? mesh.submeshIndexEnd(part) : triangles * 3;
            int at = (part + 1) * PART_WORDS;
            ranges[at] = corners.count;
            ranges[at + 2] = edges.count;
            ranges[at + 4] = listed;
            var seen = new LongOpenHashSet();
            var used = new BitSet(vertices);
            var layers = textures.apply(part);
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
                if (!layers.isEmpty()) tiles[a] = tiles[b] = tiles[c] = texels.show(layers, mesh, a, b, c);
            }
            if (list.length < listed + used.cardinality()) list = Arrays.copyOf(list, (listed + used.cardinality()) * 2);
            for (int v = used.nextSetBit(0); v >= 0; v = used.nextSetBit(v + 1)) list[listed++] = v;
            ranges[at + 1] = corners.count;
            ranges[at + 3] = edges.count;
            ranges[at + 5] = listed;
            ends[part] = corners.count;
        }
        for (int part = 0, face = 0; part < parts; part++) {
            int at = (part + 1) * PART_WORDS;
            ranges[at + 6] = texelList.size();
            for (; face < ends[part]; face++) {
                int a = corners.indices[face * 3];
                texels.list(texelList, sizes, tiles[a], face, mesh, a, corners.indices[face * 3 + 1], corners.indices[face * 3 + 2]);
            }
            ranges[at + 7] = texelList.size();
        }
        ranges[1] = corners.count;
        ranges[3] = edges.count;
        ranges[5] = listed;
        ranges[7] = texelList.size();

        int attributesAt = ranges.length + geometry.length;
        int trianglesAt = attributesAt + vertices * ATTRIBUTE_WORDS;
        int edgesAt = trianglesAt + corners.count * 4;
        int listAt = edgesAt + edges.count * 3;
        int texelsAt = listAt + listed;
        int tilesAt = texelsAt + texelList.size() + sizes.size();
        var words = new int[HEADER_WORDS + tilesAt + Math.max(texels.tiles(), 1) * SurfaceTexels.TILE_WORDS];
        words[0] = vertices;
        words[1] = parts;
        words[2] = ranges.length;
        words[3] = attributesAt;
        words[4] = trianglesAt;
        words[5] = edgesAt;
        words[6] = listAt;
        words[7] = tilesAt;
        words[8] = texelsAt;
        words[9] = Float.floatToRawIntBits((float) corners.whole());
        words[10] = Float.floatToRawIntBits((float) edges.whole());
        var bounds = bounds(geometry);
        for (int i = 0; i < bounds.length; i++) words[BOUNDS_WORD + i] = Float.floatToRawIntBits(bounds[i]);
        System.arraycopy(ranges, 0, words, HEADER_WORDS, ranges.length);
        for (int i = 0; i < geometry.length; i++) {
            words[HEADER_WORDS + ranges.length + i] = Float.floatToRawIntBits(geometry[i]);
        }
        var attributes = mesh.attributes();
        var colors = mesh.vertexColors();
        for (int v = 0; v < vertices; v++) {
            int at = HEADER_WORDS + attributesAt + v * ATTRIBUTE_WORDS;
            words[at] = Float.floatToRawIntBits(attributes[v * PhotonMesh.FLOATS_PER_ATTRIBUTE]);
            words[at + 1] = Float.floatToRawIntBits(attributes[v * PhotonMesh.FLOATS_PER_ATTRIBUTE + 1]);
            words[at + 2] = colors == null ? -1 : packed(colors, v * PhotonMesh.FLOATS_PER_COLOR);
            words[at + 3] = tiles[v];
        }
        corners.write(words, HEADER_WORDS + trianglesAt);
        edges.write(words, HEADER_WORDS + edgesAt);
        System.arraycopy(list, 0, words, HEADER_WORDS + listAt, listed);
        texelList.getElements(0, words, HEADER_WORDS + texelsAt, texelList.size());
        sizes.getElements(0, words, HEADER_WORDS + texelsAt + texelList.size(), sizes.size());
        texels.describe(words, HEADER_WORDS + tilesAt, words.length - HEADER_WORDS);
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

        private double whole() {
            return count == 0 ? 0 : sum[count - 1];
        }

        private void write(int[] words, int at) {
            double all = whole();
            for (int i = 0; i < count; i++) {
                System.arraycopy(indices, i * corners, words, at, corners);
                at += corners;
                // one without any size still has places to pick
                words[at++] = Float.floatToRawIntBits((float) (all > 0 ? sum[i] / all : (i + 1.0) / count));
            }
        }
    }
}
