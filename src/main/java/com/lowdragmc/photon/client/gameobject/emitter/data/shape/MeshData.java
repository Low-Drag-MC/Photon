package com.lowdragmc.photon.client.gameobject.emitter.data.shape;

import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.client.scene.WorldSceneRenderer;
import com.lowdragmc.lowdraglib2.client.utils.RenderUtils;
import com.lowdragmc.lowdraglib2.configurator.IConfigurable;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorSelectorConfigurator;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Scene;
import com.lowdragmc.lowdraglib2.gui.ui.styletemplate.Sprites;
import com.lowdragmc.lowdraglib2.math.Size;
import com.lowdragmc.lowdraglib2.syncdata.IPersistedSerializable;
import com.lowdragmc.lowdraglib2.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib2.utils.data.BlockInfo;
import com.lowdragmc.lowdraglib2.utils.virtuallevel.TrackedDummyWorld;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.PhotonRegistries;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.JsonModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.PhotonMesh;
import com.mojang.blaze3d.vertex.*;
import com.mojang.renderpearl.api.commands.RenderPass;
import dev.vfyjxf.taffy.style.AlignItems;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import lombok.Getter;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.Mth;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class MeshData implements IConfigurable, IPersistedSerializable {
    @Getter
    @Persisted
    private IModelSource source = new JsonModelSource();
    /**
     * The sampling geometry derived from the source's mesh, published whole so a reader (a parallel-sim worker) never
     * sees a rebuild half done. {@code mesh} is the instance it was built from — the shared cache hands out a fresh one
     * after any invalidation (reload listener, reload button, file polling), so an identity compare is all the
     * staleness detection needed.
     */
    private record Derived(@Nullable PhotonMesh mesh, List<Vector3f> vertices, List<Edge> edges,
                           List<Triangle> triangles, double edgeSumLength, double triangleSumArea,
                           SubmeshDomain[] submeshDomains) {
        static final Derived EMPTY = new Derived(null, List.of(), List.of(), List.of(), 0, 0, new SubmeshDomain[0]);
    }

    private volatile Derived derived = Derived.EMPTY;

    public MeshData() {
    }

    public MeshData(CompoundTag nbt) {
        deserializeNBT(Platform.getFrozenRegistry(), nbt);
    }

    public MeshData(Identifier modelLocation) {
        this(new JsonModelSource(modelLocation));
    }

    public MeshData(IModelSource source) {
        this.source = source;
    }

    public void setSource(IModelSource source) {
        this.source = source;
        clearDerived();
    }

    private synchronized void clearDerived() {
        derived = Derived.EMPTY;
    }

    /**
     * Rebuild on a topology change, refresh the positions on a pose change.
     *
     * <p>{@link Edge} and {@link Triangle} hold references to the {@code Vector3f}s in
     * {@link #vertices}, so writing new coordinates in place moves them all and allocates nothing —
     * otherwise an animated model would rebuild four objects a vertex, a frame.</p>
     *
     * <p>⚠️ Lengths and areas stay the rest pose's: they are the sampling weights, and recomputing them
     * per pose puts the O(n) back. So a stretched limb gets its unstretched share, as in Unity.</p>
     *
     * <p>⚠️ A parallel-sim worker can read a position while another thread writes it, so a particle
     * spawned on the frame a pose changes can land between the two.</p>
     */
    private Derived derived() {
        var mesh = source.getMesh();
        var current = derived;
        if (mesh == current.mesh()) return current;
        synchronized (this) {
            current = derived;
            if (mesh == current.mesh()) return current; // rebuilt by a parallel-sim worker meanwhile
            var previous = current.mesh();
            if (mesh == null) {
                current = Derived.EMPTY;
            } else if (previous != null && previous.topology() == mesh.topology()
                    && previous.vertexCount() == mesh.vertexCount()) {
                refreshPositions(current.vertices(), mesh);
                current = new Derived(mesh, current.vertices(), current.edges(), current.triangles(),
                        current.edgeSumLength(), current.triangleSumArea(), current.submeshDomains());
            } else {
                current = rebuildFrom(mesh);
            }
            derived = current;
            return current;
        }
    }

    /** Move the existing sampling geometry onto a new pose of the same topology. */
    private static void refreshPositions(List<Vector3f> vertices, PhotonMesh mesh) {
        var geometry = mesh.geometry();
        for (int vertex = 0; vertex < vertices.size(); vertex++) {
            int off = PhotonMesh.geometryOffset(vertex);
            vertices.get(vertex).set(geometry[off], geometry[off + 1], geometry[off + 2]);
        }
    }

    /**
     * ⚠️ Two weights moved when the format started welding, both towards Unity's answer: Vertex
     * emission picks among distinct vertices (no valence bias), Edge counts a shared edge once.
     */
    private static Derived rebuildFrom(PhotonMesh mesh) {
        double sumLength = 0;
        double sumArea = 0;
        var geometry = mesh.geometry();
        var indices = mesh.indices();
        var vertices = new ArrayList<Vector3f>(mesh.vertexCount());
        var edges = new ArrayList<Edge>();
        var triangles = new ArrayList<Triangle>();
        // one Vector3f per vertex, shared by every edge and triangle referencing it
        var points = new Vector3f[mesh.vertexCount()];
        for (int v = 0; v < points.length; v++) {
            int off = PhotonMesh.geometryOffset(v);
            points[v] = new Vector3f(geometry[off], geometry[off + 1], geometry[off + 2]);
            vertices.add(points[v]);
        }
        var seen = new LongOpenHashSet();
        for (int i = 0; i + 2 < indices.length; i += 3) {
            int a = indices[i], b = indices[i + 1], c = indices[i + 2];
            if (a >= points.length || b >= points.length || c >= points.length) continue;
            sumLength += addEdgeOnce(edges, seen, points, a, b);
            sumLength += addEdgeOnce(edges, seen, points, b, c);
            sumLength += addEdgeOnce(edges, seen, points, c, a);
            sumArea += addTriangle(triangles, points, a, b, c);
        }
        return new Derived(mesh, vertices, edges, triangles, sumLength, sumArea,
                new SubmeshDomain[Math.max(0, mesh.submeshCount())]);
    }

    /** Adds the edge unless an adjoining triangle already contributed it; returns the length added. */
    private static double addEdgeOnce(List<Edge> edges, LongOpenHashSet seen, Vector3f[] points, int a, int b) {
        long key = a < b ? ((long) a << 32) | b : ((long) b << 32) | a;
        if (!seen.add(key)) {
            return 0;
        }
        return addEdge(edges, points, a, b);
    }

    @Nullable
    public PhotonMesh currentMesh() {
        return derived().mesh();
    }

    public double getEdgeSumLength() {
        return derived().edgeSumLength();
    }

    public double getTriangleSumArea() {
        return derived().triangleSumArea();
    }

    public int getSubmeshCount() {
        var mesh = currentMesh();
        return mesh == null ? 0 : mesh.submeshCount();
    }

    @Nullable
    public SubmeshDomain getSubmeshDomain(int materialIndex) {
        var current = derived();
        var mesh = current.mesh();
        var domains = current.submeshDomains();
        if (mesh == null || domains.length <= 1) return null;
        int clamped = Math.clamp(materialIndex, 0, domains.length - 1);
        synchronized (domains) {
            var cached = domains[clamped];
            if (cached == null) {
                domains[clamped] = cached = buildSubmeshDomain(mesh, current.vertices(), clamped);
            }
            return cached;
        }
    }

    private static SubmeshDomain buildSubmeshDomain(PhotonMesh mesh, List<Vector3f> vertices, int submeshIndex) {
        int start = mesh.submeshIndexStart(submeshIndex);
        int end = mesh.submeshIndexEnd(submeshIndex);
        var indices = mesh.indices();
        var vSeen = new it.unimi.dsi.fastutil.ints.IntOpenHashSet();
        var eSeen = new LongOpenHashSet();
        var vList = new it.unimi.dsi.fastutil.ints.IntArrayList();
        var eList = new ArrayList<Edge>();
        var tList = new ArrayList<Triangle>();
        double sumLen = 0;
        double sumArea = 0;
        for (int i = start; i + 2 < end; i += 3) {
            int a = indices[i], b = indices[i + 1], c = indices[i + 2];
            if (a >= vertices.size() || b >= vertices.size() || c >= vertices.size()) continue;
            if (vSeen.add(a)) vList.add(a);
            if (vSeen.add(b)) vList.add(b);
            if (vSeen.add(c)) vList.add(c);
            sumLen += addSubEdgeOnce(vertices, eSeen, eList, a, b);
            sumLen += addSubEdgeOnce(vertices, eSeen, eList, b, c);
            sumLen += addSubEdgeOnce(vertices, eSeen, eList, c, a);
            var tri = new Triangle(vertices.get(a), vertices.get(b), vertices.get(c), a, b, c);
            if (tri.area > 0) {
                tList.add(tri);
                sumArea += tri.area;
            }
        }
        return new SubmeshDomain(vList.toIntArray(), eList, tList, sumLen, sumArea);
    }

    private static double addSubEdgeOnce(List<Vector3f> vertices, LongOpenHashSet seen, List<Edge> dest, int a,
                                         int b) {
        long key = a < b ? ((long) a << 32) | b : ((long) b << 32) | a;
        if (!seen.add(key)) return 0;
        var edge = new Edge(vertices.get(a), vertices.get(b), a, b);
        if (edge.length > 0) dest.add(edge);
        return edge.length;
    }

    public Vector3f sampleNormal(int ia, int ib, int ic, float wa, float wb, float wc, Vector3f out) {
        var mesh = derived.mesh();
        if (mesh == null) return out.set(0f, 1f, 0f);
        var geom = mesh.geometry();
        int count = mesh.vertexCount();
        float nx = 0f, ny = 0f, nz = 0f;
        if (wa != 0f && ia >= 0 && ia < count) {
            int off = PhotonMesh.geometryOffset(ia) + 3;
            nx += geom[off] * wa;
            ny += geom[off + 1] * wa;
            nz += geom[off + 2] * wa;
        }
        if (wb != 0f && ib >= 0 && ib < count) {
            int off = PhotonMesh.geometryOffset(ib) + 3;
            nx += geom[off] * wb;
            ny += geom[off + 1] * wb;
            nz += geom[off + 2] * wb;
        }
        if (wc != 0f && ic >= 0 && ic < count) {
            int off = PhotonMesh.geometryOffset(ic) + 3;
            nx += geom[off] * wc;
            ny += geom[off + 1] * wc;
            nz += geom[off + 2] * wc;
        }
        out.set(nx, ny, nz);
        if (out.lengthSquared() > 1e-12f && out.isFinite()) {
            return out.normalize();
        }
        return out.set(0f, 1f, 0f);
    }

    public void sampleColor(int ia, int ib, int ic, float wa, float wb, float wc, ShapeSampleContext ctx) {
        var mesh = derived.mesh();
        if (mesh == null) return;
        var colors = mesh.vertexColors();
        if (colors == null) return;
        int count = mesh.vertexCount();
        float r = 0f, g = 0f, b = 0f, a = 0f;
        float wSum = 0f;
        if (wa > 0f && ia >= 0 && ia < count) {
            int off = ia * PhotonMesh.FLOATS_PER_COLOR;
            r += colors[off] * wa;
            g += colors[off + 1] * wa;
            b += colors[off + 2] * wa;
            a += colors[off + 3] * wa;
            wSum += wa;
        }
        if (wb > 0f && ib >= 0 && ib < count) {
            int off = ib * PhotonMesh.FLOATS_PER_COLOR;
            r += colors[off] * wb;
            g += colors[off + 1] * wb;
            b += colors[off + 2] * wb;
            a += colors[off + 3] * wb;
            wSum += wb;
        }
        if (wc > 0f && ic >= 0 && ic < count) {
            int off = ic * PhotonMesh.FLOATS_PER_COLOR;
            r += colors[off] * wc;
            g += colors[off + 1] * wc;
            b += colors[off + 2] * wc;
            a += colors[off + 3] * wc;
            wSum += wc;
        }
        if (wSum > 0f) {
            float cr = r / wSum, cg = g / wSum, cb = b / wSum, ca = a / wSum;
            ctx.setVertexColor(
                    Float.isFinite(cr) ? Math.clamp(cr, 0f, 1f) : 1f,
                    Float.isFinite(cg) ? Math.clamp(cg, 0f, 1f) : 1f,
                    Float.isFinite(cb) ? Math.clamp(cb, 0f, 1f) : 1f,
                    Float.isFinite(ca) ? Math.clamp(ca, 0f, 1f) : 1f);
        }
    }

    public void sampleUv(int ia, int ib, int ic, float wa, float wb, float wc, int channel, ShapeSampleContext ctx) {
        var mesh = derived.mesh();
        if (mesh == null) return;
        int count = mesh.vertexCount();
        float u = 0f, v = 0f;
        if (channel <= 0) {
            var attrs = mesh.attributes();
            var sprites = mesh.spriteBounds();
            boolean remap = sprites.length > 0;
            if (wa != 0f && ia >= 0 && ia < count) {
                int off = PhotonMesh.attributeOffset(ia);
                float cu = attrs[off], cv = attrs[off + 1];
                if (remap) {
                    int s = PhotonMesh.spriteOffset(ia);
                    float du = sprites[s + 2] - sprites[s], dv = sprites[s + 3] - sprites[s + 1];
                    cu = Math.abs(du) > 1e-6f ? (cu - sprites[s]) / du : 0.5f;
                    cv = Math.abs(dv) > 1e-6f ? (cv - sprites[s + 1]) / dv : 0.5f;
                }
                u += cu * wa;
                v += cv * wa;
            }
            if (wb != 0f && ib >= 0 && ib < count) {
                int off = PhotonMesh.attributeOffset(ib);
                float cu = attrs[off], cv = attrs[off + 1];
                if (remap) {
                    int s = PhotonMesh.spriteOffset(ib);
                    float du = sprites[s + 2] - sprites[s], dv = sprites[s + 3] - sprites[s + 1];
                    cu = Math.abs(du) > 1e-6f ? (cu - sprites[s]) / du : 0.5f;
                    cv = Math.abs(dv) > 1e-6f ? (cv - sprites[s + 1]) / dv : 0.5f;
                }
                u += cu * wb;
                v += cv * wb;
            }
            if (wc != 0f && ic >= 0 && ic < count) {
                int off = PhotonMesh.attributeOffset(ic);
                float cu = attrs[off], cv = attrs[off + 1];
                if (remap) {
                    int s = PhotonMesh.spriteOffset(ic);
                    float du = sprites[s + 2] - sprites[s], dv = sprites[s + 3] - sprites[s + 1];
                    cu = Math.abs(du) > 1e-6f ? (cu - sprites[s]) / du : 0.5f;
                    cv = Math.abs(dv) > 1e-6f ? (cv - sprites[s + 1]) / dv : 0.5f;
                }
                u += cu * wc;
                v += cv * wc;
            }
            ctx.setUv(u, v, true);
        } else {
            var extra = mesh.extraUv(channel);
            if (extra == null) {
                ctx.setUv(0f, 0f, true);
                return;
            }
            if (wa != 0f && ia >= 0 && ia < count) {
                u += extra[ia * 2] * wa;
                v += extra[ia * 2 + 1] * wa;
            }
            if (wb != 0f && ib >= 0 && ib < count) {
                u += extra[ib * 2] * wb;
                v += extra[ib * 2 + 1] * wb;
            }
            if (wc != 0f && ic >= 0 && ic < count) {
                u += extra[ic * 2] * wc;
                v += extra[ic * 2 + 1] * wc;
            }
            ctx.setUv(u, v, true);
        }
    }

    public List<Vector3f> getVertices() {
        return derived().vertices();
    }

    public List<Edge> getEdges() {
        return derived().edges();
    }

    public List<Triangle> getTriangles() {
        return derived().triangles();
    }

    @Nullable
    public Vector3f getRandomVertex(float t) {
        var vertices = getVertices();
        if (vertices.isEmpty()) return null;
        return vertices.get(Math.clamp((int) (vertices.size() * t), 0, vertices.size() - 1));
    }

    @Nullable
    public Edge getRandomEdge(float t) {
        var current = derived();
        var edges = current.edges();
        if (edges.isEmpty()) return null;
        var l = t * current.edgeSumLength();
        var cl = 0d;
        for (Edge edge : edges) {
            if (l <= edge.length + cl) {
                return edge;
            }
            cl += edge.length;
        }
        return edges.getLast();
    }

    @Nullable
    public Triangle getRandomTriangle(float t) {
        var current = derived();
        var triangles = current.triangles();
        if (triangles.isEmpty()) return null;
        var a = t * current.triangleSumArea();
        var ca = 0d;
        for (var triangle : triangles) {
            if (a <= triangle.area + ca) {
                return triangle;
            }
            ca += triangle.area;
        }
        return triangles.getLast();
    }

    private static double addEdge(List<Edge> edges, Vector3f[] points, int ia, int ib) {
        var ab = new Edge(points[ia], points[ib], ia, ib);
        if (ab.length > 0) {
            edges.add(ab);
        }
        return ab.length;
    }

    private static double addTriangle(List<Triangle> triangles, Vector3f[] points, int ia, int ib, int ic) {
        var abc = new Triangle(points[ia], points[ib], points[ic], ia, ib, ic);
        if (abc.area > 0) {
            triangles.add(abc);
        }
        return abc.area;
    }

    @Override
    public void deserialize(@NotNull ValueInput input) {
        IPersistedSerializable.super.deserialize(input);
        if (input.child("source").isEmpty()) {
            // legacy (pre-v5) payloads store a bare json model id; editor resource files and pasted
            // NBT bypass the project datafixer, so keep these in-place fallbacks
            var modelLocation = input.getString("modelLocation");
            if (modelLocation.isPresent()) {
                source = new JsonModelSource(Identifier.parse(modelLocation.get()));
            } else if (input.getString("type").isPresent()) {
                // a bare IModelSource wrapper {type, data} (renderer payloads before MeshData wrapping)
                source = IModelSource.deserializeWrapper(toCompound(input));
            }
        }
        clearDerived();
    }

    private static CompoundTag toCompound(ValueInput input) {
        var tag = new CompoundTag();
        for (var key : input.keySet()) {
            input.read(key, ExtraCodecs.NBT).ifPresent(value -> tag.put(key, value));
        }
        return tag;
    }

    /** Tag-level bridge kept for editor resources and copy/paste payloads (see {@code MeshResource}). */
    public CompoundTag serializeNBT(HolderLookup.@NotNull Provider provider) {
        try (var reporter = new ProblemReporter.ScopedCollector(Photon.LOGGER)) {
            var output = TagValueOutput.createWithContext(reporter, provider);
            serialize(output);
            return output.buildResult();
        }
    }

    /** Tag-level bridge kept for editor resources and copy/paste payloads (see {@code MeshResource}). */
    public void deserializeNBT(HolderLookup.@NotNull Provider provider, @NotNull CompoundTag nbt) {
        try (var reporter = new ProblemReporter.ScopedCollector(Photon.LOGGER)) {
            deserialize(TagValueInput.create(reporter, provider, nbt));
        }
    }

    /**
     * Edge (px) of a tile preview's own FBO. One target per tile, so this is the whole memory story:
     * edge² × (4 B colour + 4 B depth), live for as long as the tile is in the panel.
     * <p>
     * 1.21 used 512 here, which was ~18× the linear size it is ever drawn at — the tile box is
     * {@code Resource#defaultUIWidth} = 30 GUI units, i.e. 120 physical px even at GUI scale 4. 128
     * covers that with no upscaling and costs 128 KB instead of 2 MB per tile; a panel of 20 meshes
     * is 2.5 MB rather than 40 MB.
     */
    private static final int TILE_FBO_SIZE = 128;

    /**
     * The preview as an inspector/inline slot expects it: an inset, bordered square, orbitable with
     * the mouse, drawn by the immediate renderer (there is only ever one or two on screen).
     */
    public Scene createInspectorPreview() {
        var scene = buildPreview(null);
        scene.layout(layout -> {
            layout.setAspectRatio(1.0f);
            layout.widthPercent(80);
            layout.alignSelf(AlignItems.CENTER);
            layout.paddingAll(3);
        });
        scene.style(style -> style.backgroundTexture(Sprites.BORDER1_RT1));
        scene.moveInlineAsDefault();
        scene.addClass("preview_bg");
        return scene;
    }

    /**
     * The resource panel's tile: its own fixed-size FBO rather than the immediate renderer, because a
     * panel holds dozens of these and rendering each at GUI resolution every frame is what 1.21
     * avoided by going through an FBO.
     * <p>
     * Not interactive: a tile has to stay draggable (that is how a mesh is dragged onto an emitter)
     * and clickable to select, but {@link Scene} otherwise claims MOUSE_DOWN/WHEEL/DRAG to orbit its
     * camera and swallows both. Orbiting is a feature of the inspector preview, not of a 30px tile.
     */
    public Scene createTilePreview() {
        var scene = buildPreview(Size.of(TILE_FBO_SIZE, TILE_FBO_SIZE));
        scene.setIntractable(false);
        return scene;
    }

    /** A wireframe preview of this mesh, auto-framed to whatever geometry the source yields.
     *  {@code fboSize} non-null selects the FBO renderer at that resolution. */
    private Scene buildPreview(@Nullable Size fboSize) {
        var scene = new Scene();
        var level = new TrackedDummyWorld();
        level.addBlock(BlockPos.ZERO, BlockInfo.fromBlock(Blocks.AIR));
        scene.setRenderFacing(false);
        scene.setRenderSelect(false);
        // the preview world is a single AIR block and the wireframe is drawn from MeshData, not from
        // world content — ticking it every tick, once per preview on screen, buys nothing
        scene.setTickWorld(false);
        scene.createScene(level, fboSize != null, fboSize);
        var renderer = scene.<WorldSceneRenderer>getRenderer();
        assert renderer != null;
        // createScene wires a hover callback, and a non-null one makes every frame ray-trace the
        // world. Nothing here consumes hover state (renderFacing/renderSelect/showHoverBlockTips are
        // all off), so drop it — 1.21 did this explicitly ("better performance") and the port lost it.
        renderer.setOnLookingAt(null);
        if (fboSize != null) {
            renderer.setFov(40); // 1.21's tile framing
        }
        scene.setRenderedCore(Collections.singleton(BlockPos.ZERO), null);
        // Re-frame whenever the underlying geometry changes (obj set/hot-reloaded, source switched):
        // the scene isn't rebuilt on every edit and drawLineFrames reads the live mesh each frame, so a
        // fixed build-time camera would leave edits off-screen until the panel is rebuilt. The shared
        // cache hands out a fresh PhotonMesh after any invalidation, so an identity compare is enough.
        var framed = new PhotonMesh[]{null};
        scene.setBeforeWorldRender(s -> {
            var mesh = source.getMesh();
            if (mesh == framed[0]) return;
            framed[0] = mesh;
            frame(s);
        });
        // drawn into the scene's pass, over everything in it
        scene.setOverlay(ctx -> drawLineFrames(ctx.renderPass(), new PoseStack()));
        return scene;
    }

    /** Point the preview camera at the mesh's bounding box, so any model size fills the slot. */
    private void frame(Scene scene) {
        var min = new Vector3f(Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE);
        var max = new Vector3f(-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE);
        var vertices = getVertices();
        if (vertices.isEmpty()) {
            min.set(0, 0, 0);
            max.set(1, 1, 1);
        } else {
            for (var vertex : vertices) {
                min.min(vertex);
                max.max(vertex);
            }
        }
        // +0.5 for the same reason drawLineFrames adds it: mesh space is centered, the preview
        // block spans 0..1
        scene.setCenter(new Vector3f((min.x + max.x) / 2f + 0.5F,
                (min.y + max.y) / 2f + 0.5F,
                (min.z + max.z) / 2f + 0.5F));
        var extent = Math.max(Math.max(max.x - min.x, max.y - min.y), max.z - min.z) + 1;
        scene.setZoom((float) (3.5 * Math.sqrt(Math.max(extent, 1))));
        scene.setCameraYawAndPitch(-135, 25);
    }

    // drawn through LDLib2's immediate path with the vanilla lines render type, into the scene's pass
    public void drawLineFrames(RenderPass pass, PoseStack poseStack) {
        var edges = getEdges();
        if (edges.isEmpty()) return;
        RenderUtils.drawImmediate(pass, RenderTypes.lines(), buffer -> emitLineFrames(poseStack, buffer, edges));
    }

    private static void emitLineFrames(PoseStack poseStack, VertexConsumer buffer, List<Edge> edges) {
        var mat = poseStack.last().pose();
        for (var edge : edges) {
            var a = edge.a;
            var b = edge.b;
            float f = b.x - a.x;
            float f1 = b.y - a.y;
            float f2 = b.z - a.z;
            float f3 = Mth.sqrt(f * f + f1 * f1 + f2 * f2);
            f /= f3;
            f1 /= f3;
            f2 /= f3;

            // +0.5: mesh space is centered, the preview block spans 0..1 (origin sits at block center)
            buffer.addVertex(mat, a.x + 0.5f, a.y + 0.5f, a.z + 0.5f).setColor(-1).setNormal(poseStack.last(), f, f1, f2).setLineWidth(10);
            buffer.addVertex(mat, b.x + 0.5f, b.y + 0.5f, b.z + 0.5f).setColor(-1).setNormal(poseStack.last(), f, f1, f2).setLineWidth(10);
        }
    }

    @Override
    public void buildConfigurator(ConfiguratorGroup father) {
        father.addConfigurators(new Configurator("ldlib.gui.editor.group.preview").addChild(createInspectorPreview()));
        father.addConfigurator(new ConfiguratorSelectorConfigurator<>(
                "photon.model_source",
                () -> source.name(),
                name -> setSource(PhotonRegistries.MODEL_SOURCES.get(name).value().get()),
                "json_model",
                true,
                // resource_mesh is a live reference, not a first-class geometry source — it exists only
                // for drag/dialog picks, so a resource shouldn't be able to reference another resource
                PhotonRegistries.MODEL_SOURCES.keys().stream().filter(k -> !k.equals("resource_mesh")).toList(),
                s -> "photon.model_source." + s,
                (name, group) -> source.buildConfigurator(group)));
    }

    public record SubmeshDomain(int[] vertexIndices, List<Edge> edges, List<Triangle> triangles,
                                double edgeSumLength, double triangleSumArea) {
        @Nullable
        public Edge getEdgeAt(float t) {
            if (edges.isEmpty()) return null;
            double l = t * edgeSumLength;
            double cl = 0;
            for (var edge : edges) {
                if (l <= edge.length + cl) return edge;
                cl += edge.length;
            }
            return edges.getLast();
        }

        @Nullable
        public Triangle getTriangleAt(float t) {
            if (triangles.isEmpty()) return null;
            double a = t * triangleSumArea;
            double ca = 0;
            for (var tri : triangles) {
                if (a <= tri.area + ca) return tri;
                ca += tri.area;
            }
            return triangles.getLast();
        }
    }

    public static class Edge {

        public final Vector3f a, b;
        public final int ia, ib;
        public final double length;

        public Edge(Vector3f a, Vector3f b) {
            this(a, b, -1, -1);
        }

        public Edge(Vector3f a, Vector3f b, int ia, int ib) {
            this.a = a;
            this.b = b;
            this.ia = ia;
            this.ib = ib;
            length = new Vector3f(a).sub(b).length();
        }
    }

    public static class Triangle {

        public final Vector3f a, b, c;
        public final int ia, ib, ic;
        public final double area;

        public Triangle(Vector3f a, Vector3f b, Vector3f c) {
            this(a, b, c, -1, -1, -1);
        }

        public Triangle(Vector3f a, Vector3f b, Vector3f c, int ia, int ib, int ic) {
            this.a = a;
            this.b = b;
            this.c = c;
            this.ia = ia;
            this.ib = ib;
            this.ic = ic;
            var nx = (b.y - a.y) * (c.z - a.z) - (b.z - a.z) * (c.y - a.y);
            var ny = (b.z - a.z) * (c.x - a.x) - (b.x - a.x) * (c.z - a.z);
            var nz = (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x);
            area = 0.5 * Math.sqrt(nx * nx + ny * ny + nz * nz);
        }
    }

    @Override
    public boolean equals(Object o) {
        if (o == null || getClass() != o.getClass()) return false;
        MeshData meshData = (MeshData) o;
        return source.equals(meshData.source);
    }

    @Override
    public int hashCode() {
        return source.hashCode();
    }
}
