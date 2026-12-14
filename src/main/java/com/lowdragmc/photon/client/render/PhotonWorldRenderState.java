package com.lowdragmc.photon.client.render;

import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.PhotonConfig;
import com.lowdragmc.photon.client.compat.iris.IrisCompat;
import com.lowdragmc.photon.client.light.DynamicLightRenderer;
import com.lowdragmc.photon.client.compat.iris.IrisCompositeMode;
import com.lowdragmc.photon.client.compat.iris.IrisFrameTarget;
import com.lowdragmc.photon.client.gameobject.RuntimeValue;
import com.lowdragmc.photon.client.gameobject.emitter.data.RendererSetting;
import com.lowdragmc.photon.client.postfx.runtime.MaskGroups;
import com.lowdragmc.photon.client.postfx.runtime.PostEffectStack;
import com.lowdragmc.photon.client.postfx.runtime.RenderGraphExecutor;
import com.lowdragmc.photon.client.postfx.runtime.SceneBlit;
import com.lowdragmc.photon.client.render.pass.PassState;
import com.lowdragmc.photon.client.render.portal.PortalPart;
import com.lowdragmc.photon.client.render.portal.PortalPass;
import com.lowdragmc.photon.client.render.portal.PortalStencil;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.systems.ScissorState;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.oit.OitStage;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.joml.Vector4fc;
import org.lwjgl.system.MemoryUtil;

import javax.annotation.Nullable;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The draw engine behind {@link PhotonFeatureRenderer}. {@link Frame#prepare()} bakes, sorts, uploads and resolves
 * everything before any pass opens; {@link Frame#execute(PhotonStage)} only records draws.
 * <p>
 * Within a stage, jobs sort as 1.21's buckets did ({@link PhotonDrawOrder}): sorting layer, order in layer, sorting
 * groups, distance for the emitters that ask for it, and submission otherwise. A draw brings its material's pipeline as
 * authored; the stage draws it in the form its target needs ({@link PassState}): premultiplied into the deferred layer,
 * or as a part of a stencil portal ({@link PortalPass}), whose phase runs before the stage's other draws.
 * <p>
 * Draws land in Photon's HDR target: {@link PhotonDrawTarget} (seeded from the output and composited back) or
 * {@link PhotonFXLayer} (starts empty, merged later by {@link FXCompositeMode#LATE} or a shader pack).
 */
public final class PhotonWorldRenderState {

    // ---- the job model the emitters bake into ----------------------------------------------------

    /** One sortable draw in Photon's slot: a baked-mesh {@link Job} or an {@link InstancedJob}. */
    public sealed interface DrawJob permits Job, InstancedJob {
        PhotonStage stage();

        PhotonDrawOrder order();

        /** What it shares with the other emitters' draws of the same material, which stay together unsorted. */
        Object batch();

        /** Its part in a stencil portal, null when its emitter is no portal. */
        @Nullable
        PortalPart portal();

        /** The same draw for another stage: where the view's routing moved it ({@link PortalPass#route}). */
        DrawJob withStage(PhotonStage stage);

        /** Its emitter lets it join the OIT passes ({@code RendererSetting.orderIndependentTransparency}). */
        boolean oit();
    }

    /**
     * What a job writes into the CustomMask sub-pass. Part of the run-merge test, so different groups never merge.
     *
     * @param value       the group id in 0..1
     * @param alphaCutoff 0 = whole geometry; above 0 alpha-clips against {@code clipTexture}
     */
    public record MaskWrite(float value, float alphaCutoff, @Nullable Identifier clipTexture) {

        /** The mask a flagged emitter writes; null when it isn't flagged. */
        @Nullable
        public static MaskWrite of(RendererSetting.Runtime renderer, @Nullable Identifier clipTexture) {
            if (!renderer.isWriteCustomMask()) {
                return null;
            }
            var cutoff = clipTexture == null ? 0f : renderer.getMaskAlphaCutoff();
            return new MaskWrite(MaskGroups.idOf(renderer.getMaskGroup()) / 255f, cutoff, clipTexture);
        }
    }

    /**
     * A CPU-baked mesh, consumed by {@link Frame#prepare()}. {@code backFacesFirst}: draw the back faces, then the
     * front ones, so a closed transparent mesh sorts itself ({@code MaterialSetting.isBackFacesFirst}); such a job
     * never merges into a shared run, where overlapping shells would interleave. {@code records}: the per-particle
     * records it reads, which also keep it out of a run.
     */
    public record Job(RenderType renderType, MeshData mesh, ByteBufferBuilder buffer,
                      PhotonStage stage, PhotonDrawOrder order,
                      @Nullable MaskWrite mask, boolean backFacesFirst,
                      @Nullable CpuRecords records, @Nullable PortalPart portal, boolean oit) implements DrawJob {
        @Override
        public Object batch() {
            return PortalPart.batch(renderType, portal);
        }

        @Override
        public Job withStage(PhotonStage stage) {
            return new Job(renderType, mesh, buffer, stage, order, mask, backFacesFirst, records, portal, oit);
        }
    }

    /**
     * Per-particle records a CPU job carries ({@code CpuParticleRecords}), and the {@code PHOTON_CPU_DATA} pipeline
     * that reads them in place of the material's plain one, indexed from the job's first vertex. {@code dataTexels}:
     * the record stride; {@code uvAnimMask}: the UV channels a texture sheet drives.
     */
    public record CpuRecords(@Nullable RenderPipeline pipeline, @Nullable GpuBuffer data, @Nullable GpuBuffer custom,
                             int vertsPerParticle, int dataTexels, int uvAnimMask) {
        public CpuRecords with(RenderPipeline pipeline) {
            return new CpuRecords(pipeline, data, custom, vertsPerParticle, dataTexels, uvAnimMask);
        }
    }

    /**
     * An instanced draw: base geometry + per-instance stream + the texel buffers its vertex stage reads. Textures and
     * material values are carried directly — no RenderType involved.
     *
     * @param material what it shares with the other draws of its material, whatever their variant or path: its
     *                 render type, as a CPU job's {@link #batch} is
     */
    public record InstancedJob(PhotonRenderTypes.PhotonDrawInfo.Programs programs,
                               Object material,
                               InstancedGeometry geometry,
                               DrawBindings bindings,
                               Vector3f positionOffset,
                               PhotonStage stage, PhotonDrawOrder order,
                               PhotonPipelines.InstancedGeometryKey geometryKey,
                               @Nullable MaskWrite mask, boolean backFacesFirst,
                               @Nullable PortalPart portal, boolean oit) implements DrawJob {
        @Override
        public Object batch() {
            return PortalPart.batch(material, portal);
        }

        @Override
        public InstancedJob withStage(PhotonStage stage) {
            return new InstancedJob(programs, material, geometry, bindings, positionOffset, stage, order, geometryKey,
                    mask, backFacesFirst, portal, oit);
        }
    }

    /**
     * {@code indices} null = the shared sequential-quad indices. {@code reversedIndices}: the same triangles wound
     * the other way, for a back-faces-first draw over own indices (null draws such a mesh front faces only).
     * {@code instanceInfo}: the {@code PhotonInstanceInfo} block a tile or model variant reads — its record stride,
     * texture-sheet channels and first record, for a mesh drawing a slice of its group's instances.
     * {@code meshAttr}: a model mesh's own extra attributes, bound where a material reads them.
     * {@code instances}: the group's staged records ({@code PhotonUploads.stageRecords}), uploaded once at resolve
     * however many draws read them; this one draws {@code instanceCount} of them from {@code instanceFirst} on.
     */
    public record InstancedGeometry(GpuBuffer vertices, int indexCount, @Nullable GpuBuffer indices,
                                    ByteBuffer instances, int instanceFirst, int instanceCount,
                                    @Nullable GpuBuffer points,
                                    @Nullable GpuBuffer data, @Nullable GpuBuffer customData,
                                    @Nullable GpuBuffer vat, @Nullable GpuBufferSlice vatInfo,
                                    @Nullable GpuBuffer reversedIndices,
                                    @Nullable GpuBufferSlice instanceInfo, @Nullable GpuBuffer meshAttr) {

        /** This draw's records of the staged block: all of it, or a view of its range. */
        ByteBuffer drawnInstances(int strideBytes) {
            if (instanceFirst == 0 && (long) instanceCount * strideBytes == instances.remaining()) {
                return instances;
            }
            return instances.slice(instances.position() + instanceFirst * strideBytes, instanceCount * strideBytes);
        }
    }

    /** {@link PhotonRenderTypes.PhotonDrawInfo.Bindings} with the uniform blocks resolved to slices. */
    public record DrawBindings(Map<String, Identifier> textures,
                               GpuBufferSlice materialSlice,
                               @Nullable GpuBufferSlice customSlice,
                               List<String> sceneSamplers,
                               @Nullable PhotonRenderTypes.GraphSource graph,
                               boolean legacyDepth,
                               @Nullable PhotonRenderTypes.MaterialBinder binder) {
        public DrawBindings(Map<String, Identifier> textures, GpuBufferSlice materialSlice,
                            @Nullable GpuBufferSlice customSlice, List<String> sceneSamplers,
                            @Nullable PhotonRenderTypes.GraphSource graph, boolean legacyDepth) {
            this(textures, materialSlice, customSlice, sceneSamplers, graph, legacyDepth, null);
        }
    }

    /**
     * Dev hook for the UI tests: every pipeline a frame draws with, and whether per-particle records went with it.
     * Null in play.
     */
    @Nullable
    public static BiConsumer<RenderPipeline, Boolean> drawObserver;

    // ---- shared instanced base meshes -------------------------------------------------------------

    @Nullable
    private static GpuBuffer tileQuad;
    @Nullable
    private static GpuBuffer beamQuad;
    @Nullable
    private static GpuBuffer segmentQuad;
    @Nullable
    private static GpuBuffer araQuad;

    private static GpuBuffer corners(String label, int components, float... values) {
        var bytes = MemoryUtil.memAlloc(values.length * Float.BYTES);
        try {
            for (var v : values) {
                bytes.putFloat(v);
            }
            bytes.flip();
            return RenderSystem.getDevice().createBuffer(() -> label, GpuBuffer.USAGE_VERTEX, bytes);
        } finally {
            MemoryUtil.memFree(bytes);
        }
    }

    /** Billboard corners ±1. */
    public static GpuBuffer tileQuad() {
        if (tileQuad == null) {
            tileQuad = corners("Photon tile quad", 3, 1, -1, 0, 1, 1, 0, -1, 1, 0, -1, -1, 0);
        }
        return tileQuad;
    }

    /** Beam corners: x = start/end, y = side, in the CPU emission order. */
    public static GpuBuffer beamQuad() {
        if (beamQuad == null) {
            beamQuad = corners("Photon beam quad", 2, 0, -1, 0, 1, 1, 1, 1, -1);
        }
        return beamQuad;
    }

    /** Trail segment corners: x = curr/next, y = up/down. Perimeter (curr-down, next-down, next-up,
     *  curr-up): sequential triangulation splits along curr-down/next-up like 1.21 and the CPU strip, which
     *  matters once a side is pulled in at a turn and the quad is no longer a parallelogram. */
    public static GpuBuffer segmentQuad() {
        if (segmentQuad == null) {
            segmentQuad = corners("Photon segment quad", 2, 0, -1, 1, -1, 1, 1, 0, 1);
        }
        return segmentQuad;
    }

    /** Ara ribbon corners; 1.21 winds these opposite to the trail quad. */
    public static GpuBuffer araQuad() {
        if (araQuad == null) {
            araQuad = corners("Photon ara quad", 2, 1, -1, 0, -1, 0, 1, 1, 1);
        }
        return araQuad;
    }

    // ---- frame bookkeeping ------------------------------------------------------------------------

    private static final Vector4f NO_MODULATION = new Vector4f(1, 1, 1, 1);

    /** Resources queued draws may still reference. */
    private static final List<AutoCloseable> CLOSE_AT_FRAME_END = new ArrayList<>();

    private static long frame;

    public static void closeAtFrameEnd(AutoCloseable resource) {
        CLOSE_AT_FRAME_END.add(resource);
    }

    /** Frames ended so far, to tell whether a resource was already used this frame. */
    public static long frame() {
        return frame;
    }

    private PhotonWorldRenderState() {
    }

    public static void endFrame() {
        frame++;
        for (var resource : CLOSE_AT_FRAME_END) {
            try {
                resource.close();
            } catch (Exception ignored) {
            }
        }
        CLOSE_AT_FRAME_END.clear();
        StackedDistortion.endFrame();
        PortalStencil.endFrame();
        PhotonVatUniforms.endFrame();
        PhotonInstanceUniforms.endFrame();
        DynamicLightRenderer.endFrame();
        PhotonTexelPool.endFrame();
        PhotonBloom.endFrame();
        PhotonFXLayer.endFrame();
        PhotonRenderStats.endFrame();
        PhotonRecordArena.endFrame();
        PhotonOit.endFrame();
        OpaqueDepthCapture.endFrame();
        // a frame that never reached AfterLevel must not composite its layer twice
        PhotonDeferredLayer.discardPending();
        PhotonDrawTarget.endFrame();
        PhotonMaskTarget.endFrame();
    }

    // ---- resolved draws ---------------------------------------------------------------------------

    private record BoundTexture(String sampler, GpuTextureView view, GpuSampler samplerState) {
    }

    /**
     * A fully resolved draw call. {@code instances} null = CPU geometry on binding 0 alone. {@code backFacesFirst}
     * draws twice, through {@code reversedIndices} (or the reversed sequential indices) first. {@code cpuData}: the
     * records block of a CPU-records draw. {@code pipeline} is the material's as authored until the stage puts it in
     * its pass's form ({@link #withPipeline}), or the OIT passes draw it through its variants.
     */
    private record Draw(RenderPipeline pipeline, GpuBufferSlice transforms,
                        @Nullable GpuBufferSlice material, @Nullable GpuBufferSlice custom,
                        List<BoundTexture> textures, @Nullable PhotonRenderTypes.GraphSource graph,
                        @Nullable PhotonRenderTypes.MaterialBinder binder,
                        List<String> sceneSamplers, boolean legacyDepth,
                        GpuBufferSlice vertices, @Nullable GpuBufferSlice instances,
                        @Nullable GpuBuffer points, @Nullable GpuBuffer data, @Nullable GpuBuffer customData,
                        @Nullable GpuBuffer vat, @Nullable GpuBufferSlice vatInfo,
                        @Nullable GpuBufferSlice instanceInfo, @Nullable GpuBuffer meshAttr,
                        @Nullable GpuBufferSlice cpuData,
                        @Nullable GpuBuffer indices, IndexType indexType, PrimitiveTopology sequentialTopology,
                        int indexCount, int instanceCount, int baseVertex,
                        boolean backFacesFirst, @Nullable GpuBuffer reversedIndices,
                        @Nullable PortalPart portal) implements PortalPass.Draw<Draw> {

        @Override
        public Draw withPipeline(RenderPipeline pipeline) {
            return pipeline == this.pipeline ? this : new Draw(pipeline, transforms, material, custom, textures, graph,
                    binder, sceneSamplers, legacyDepth, vertices, instances, points, data, customData, vat, vatInfo,
                    instanceInfo, meshAttr, cpuData, indices, indexType, sequentialTopology, indexCount,
                    instanceCount, baseVertex, backFacesFirst, reversedIndices, portal);
        }

        @Override
        public boolean readsSceneDepth() {
            for (var name : sceneSamplers) {
                if (isDepthSampler(name)) return true;
            }
            return false;
        }

        int vertexBindings() {
            return instances == null ? 1 : 2;
        }

        boolean wireframe() {
            return PhotonPipelines.isWireframe(pipeline);
        }

        /** Drawn into the stacked-distortion sum rather than the frame. */
        boolean stacked() {
            return StackedDistortion.isStacked(pipeline);
        }

        /** A pass holds draws with the same vertex-binding count and the same colour target. */
        boolean sharesPass(Draw other) {
            return vertexBindings() == other.vertexBindings() && stacked() == other.stacked();
        }
    }

    private record MaskDraw(RenderPipeline pipeline, GpuBufferSlice transforms, GpuBufferSlice block,
                            BoundTexture clip, Draw geometry) {
    }

    private static final class Stage {
        final List<Draw> draws = new ArrayList<>();
        final List<MaskDraw> maskDraws = new ArrayList<>();
        /** The stencil portals among the stage's draws, drawn before the rest; null when there are none. */
        @Nullable
        PortalPass.Phase<Draw> portal;
        final EnumMap<PrimitiveTopology, Integer> sequentialIndexCounts = new EnumMap<>(PrimitiveTopology.class);
        /** The same, wound the other way, for back-faces-first draws. */
        final EnumMap<PrimitiveTopology, Integer> reversedIndexCounts = new EnumMap<>(PrimitiveTopology.class);
        boolean needsSceneColor;
        boolean needsSceneDepth;
        boolean needsLegacyDepth;

        boolean isEmpty() {
            return draws.isEmpty() && (portal == null || portal.isEmpty());
        }

        /** What {@code resolved} holds, into this one (a frame's own stages are final). */
        void take(Stage resolved) {
            draws.addAll(resolved.draws);
            maskDraws.addAll(resolved.maskDraws);
            sequentialIndexCounts.putAll(resolved.sequentialIndexCounts);
            reversedIndexCounts.putAll(resolved.reversedIndexCounts);
            needsSceneColor = resolved.needsSceneColor;
            needsSceneDepth = resolved.needsSceneDepth;
            needsLegacyDepth = resolved.needsLegacyDepth;
            portal = resolved.portal;
        }
    }

    /**
     * One view's Photon work for one frame, created by {@link PhotonFXRenderState#submit}. An editor scene lights
     * through it ({@link PhotonViewSettings#lights}): it has no level-stage events, so its lights begin at the
     * prepare, light the opaque scene after Photon's opaque stage and put their haze on after the last one. The
     * world does the same from the level events.
     */
    public static final class Frame {
        private final List<PhotonBakeTask> tasks;
        private final PhotonViewSettings settings;
        private boolean prepared;
        private final EnumMap<PhotonStage, Stage> inline = new EnumMap<>(PhotonStage.class);
        private final Stage layer = new Stage();
        /** Under a shader pack every draw goes into the layer. */
        private boolean packLayer;
        /** A stage before the last drew into the layer (under a shader pack). */
        private boolean drewIntoLayer;
        /** Under improved transparency: the translucent draws that join the OIT passes ({@link PhotonOit}). */
        private final Stage oit = new Stage();
        /** What the OIT draws bind, made before the OIT passes open ({@link #prepareOit}). */
        @Nullable
        private Indices oitIndices;
        @Nullable
        private GpuTextureView oitSceneDepth;
        @Nullable
        private GpuTextureView oitLegacyDepth;
        /** The accumulation drew them this frame; if it never did, the last stage draws them the classic way. */
        private boolean oitDrawn;

        Frame(List<PhotonBakeTask> tasks, PhotonViewSettings settings) {
            this.tasks = tasks;
            this.settings = settings;
        }

        public PhotonViewSettings settings() {
            return settings;
        }

        /** Idempotent: both phases of a view prepare, only the first does the work. No pass may be open. */
        public void prepare() {
            if (prepared) {
                return;
            }
            prepared = true;
            var began = PhotonRenderStats.begin();
            try {
                bake();
            } finally {
                PhotonRenderStats.end(PhotonRenderStats.Cpu.PREPARE, began);
            }
        }

        private void bake() {
            RuntimeValue.advance();
            if (settings.lights() != null) {
                DynamicLightRenderer.beginScene(settings.lights());
            }
            var output = PhotonRenderOutput.color();
            PhotonEngineUniforms.ensure(output == null ? 1 : output.getWidth(0),
                    output == null ? 1 : output.getHeight(0));
            var baked = new ArrayList<DrawJob>();
            // the per-particle part may be left to workers, the jobs keep the order of this loop
            var sink = new PhotonBakeWork.Sink();
            try {
                for (var task : tasks) {
                    task.bake(settings, sink);
                }
            } catch (RuntimeException | Error e) {
                sink.discard();
                throw e;
            }
            sink.drainInto(baked);
            try {
                resolveStages(baked);
            } finally {
                // after every stage resolved: a group's materials share its mesh, and may land in different stages
                baked.forEach(PhotonWorldRenderState::close);
            }
        }

        private void resolveStages(List<DrawJob> baked) {
            // the view's whole frame is known now: a portal group's draws must meet in one pass
            PortalPass.route(baked);

            var opaque = new ArrayList<DrawJob>();
            var translucent = new ArrayList<DrawJob>();
            var deferred = new ArrayList<DrawJob>();
            for (var job : baked) {
                switch (job.stage()) {
                    case AFTER_OPAQUE_FEATURES -> opaque.add(job);
                    case AFTER_TRANSLUCENT_PARTICLES -> translucent.add(job);
                    case DEFERRED -> deferred.add(job);
                }
            }
            packLayer = PremultipliedBlendPlan.isLayerStage(PhotonStage.LAST);
            if (packLayer) {
                deferred.addAll(translucent);
                translucent.clear();
            }
            var oitJobs = new ArrayList<DrawJob>();
            if (!packLayer && PhotonFrameSeams.isPreparingOit()) {
                // both modes: what LATE holds its layer back for (water slicing an effect, clouds over it) is what
                // the OIT resolve gets right; the variant replaces the layer's premultiplied blend
                translucent.removeIf(job -> joinsOit(job) && oitJobs.add(job));
                deferred.removeIf(job -> joinsOit(job) && oitJobs.add(job));
            }
            // a draw of a layer stage accumulates into a transparent layer, whatever pass records it (a shader pack's
            // opaque stage included)
            inline.put(PhotonStage.AFTER_OPAQUE_FEATURES, resolve(opaque,
                    passOf(PhotonStage.AFTER_OPAQUE_FEATURES), false));
            var translucentStage = resolve(translucent, passOf(PhotonStage.AFTER_TRANSLUCENT_PARTICLES), false);
            inline.put(PhotonStage.AFTER_TRANSLUCENT_PARTICLES, translucentStage);
            layer.take(resolve(deferred, PassState.LAYER, false));
            // the OIT passes draw the authored pipelines through their variants, which bring their own blend; the
            // order of their draws doesn't matter: alike ones are drawn together, as one where they can
            oit.take(resolve(oitJobs, PassState.IN_PLACE, true));
            // LATE tests against the opaque depth snapshot, taken later this frame; a pack uses the live depth
            if (!layer.isEmpty() && !packLayer && !IrisCompat.isUsingShaderPack()) {
                OpaqueDepthCapture.demand();
            }
            // vanilla grows the shared index buffers once after every prepare; a later growth closes them under draws
            for (var stage : List.of(inline.get(PhotonStage.AFTER_OPAQUE_FEATURES), translucentStage, layer, oit)) {
                stage.sequentialIndexCounts.forEach((topology, count) ->
                        RenderSystem.getSequentialBuffer(topology).requestIndexCount(count));
            }
        }

        /**
         * At the after-opaque seam, before the OIT passes (inside which nothing can be made): the OIT draws' indices,
         * the opaque depth their soft fades read, the lights' bindings and their mask.
         */
        public void prepareOit() {
            if (oit.isEmpty() || oitIndices != null) {
                return;
            }
            oitIndices = Indices.of(oit);
            if (oit.needsSceneDepth) {
                var depth = PhotonRenderOutput.depth();
                var capture = depth == null ? null : PhotonSceneCapture.captureDepth(depth);
                oitSceneDepth = capture != null ? capture : PhotonSceneCapture.standInDepth();
                if (oit.needsLegacyDepth) {
                    oitLegacyDepth = capture != null ? PhotonSceneCapture.legacyDepth(capture)
                            : PhotonSceneCapture.legacyStandInDepth();
                }
            }
            DynamicLightRenderer.ensureBindings();
            // against the opaque depth: past the composite their own nearest depth would z-fight the redraw
            writeMask(oit, settings.effects() ? settings.postEffects() : null);
        }

        /** The OIT draws into vanilla's pass for {@code stage}, which holds the OIT targets and default uniforms. */
        public void executeOit(OitStage stage, RenderPass pass) {
            if (oit.isEmpty() || oitIndices == null) {
                return;
            }
            var began = PhotonRenderStats.begin();
            PhotonRenderStats.gpuBegin(pass);
            // light adds nothing to the transmittance (vanilla's shader discards every such fragment there): not drawn
            var skipLight = stage == OitStage.TRANSMITTANCE;
            var recorded = recordInto(pass, oit.draws, oitIndices,
                    draw -> skipLight && PhotonOit.addsLight(draw.pipeline()) ? null
                            : PhotonOit.variant(draw.pipeline(), stage),
                    null, oitSceneDepth, oitLegacyDepth, stage == OitStage.ACCUMULATE, true);
            // hand the pass back as it came: what draws after us has no instance stream
            pass.setVertexBuffer(1, null);
            PhotonRenderStats.gpuEnd(pass);
            PhotonRenderStats.end(PhotonRenderStats.Cpu.RECORD, began);
            if (stage == OitStage.ACCUMULATE && recorded > 0) {
                oitDrawn = true;
                PhotonOit.noteDrawn(PhotonConfig.INSTANCE.enableBloom.get() && settings.bloom(), recorded);
            }
        }

        /**
         * Whether {@link #execute}{@code (stage)} would do anything: draw, merge the layer, run the chain or light a
         * scene. Asked by a seam before it splits a pass for the frame; prepares the frame first if it has not been.
         */
        public boolean hasWork(PhotonStage stage) {
            prepare();
            var inlineStage = inline.get(stage);
            if (inlineStage != null && !inlineStage.isEmpty()) {
                return true;
            }
            if (settings.lights() != null) {
                return true;
            }
            if (stage != PhotonStage.LAST) {
                return false;
            }
            var stack = settings.effects() ? settings.postEffects() : null;
            // an earlier stage that drew into the layer (under a shader pack) leaves its merge to the last one
            // the OIT draws need the last stage only when the OIT passes did not draw them
            return drewIntoLayer || !layer.isEmpty() || !oit.isEmpty() && !oitDrawn
                    || stack != null && stack.wantsExecution();
        }

        /** The last stage also draws and merges the layer and runs the post-effect chain, even with no jobs. */
        public void execute(PhotonStage stage) {
            var began = PhotonRenderStats.begin();
            try {
                executeStage(stage);
            } finally {
                PhotonRenderStats.end(PhotonRenderStats.Cpu.RECORD, began);
            }
        }

        private void executeStage(PhotonStage stage) {
            if (!prepared) {
                prepare();
            }
            var last = stage == PhotonStage.LAST;
            // views on their own clock (the editor timeline) get their own Globals
            var substituted = PhotonGlobals.substitute();
            try {
                var bloom = PhotonConfig.INSTANCE.enableBloom.get() && settings.bloom();
                var chainStack = settings.effects() ? settings.postEffects() : null;
                var inlineStage = inline.get(stage);
                // with a layer, the chain runs after the layer composite instead (PhotonPostFX) — also when only an
                // earlier stage drew into it
                var runChainHere = last && layer.isEmpty() && !drewIntoLayer;
                if (last && !oit.isEmpty() && !oitDrawn) {
                    // the OIT passes never drew them (the frame went classic after all): in place, as ever
                    drain(oit, bloom, chainStack, false, false, false);
                }
                if (inlineStage != null) {
                    // under a shader pack whatever lands on the main target is overwritten by the pack: earlier stages
                    // draw into the FX layer too, merged and bloomed with the last one
                    var intoLayer = packLayer && !last;
                    drain(inlineStage, bloom && !intoLayer, intoLayer ? null : chainStack, runChainHere && !intoLayer,
                            intoLayer, false);
                    drewIntoLayer |= intoLayer && !inlineStage.isEmpty();
                }
                if (settings.lights() != null && stage == PhotonStage.AFTER_OPAQUE_FEATURES) {
                    // as in the world: the opaque FX are lit with the blocks
                    DynamicLightRenderer.lightScene();
                }
                if (last) {
                    drain(layer, bloom, chainStack, false, true, !packLayer);
                    if (bloom && drewIntoLayer && layer.isEmpty()) {
                        // only an earlier stage drew into the layer: its drain left the bloom to this one
                        bloomLayer(outputSize());
                    }
                    // inside the level render: Iris consumes its colortex at the end of renderLevel
                    finishLayer(outputSize());
                    if (settings.lights() != null) {
                        // the haze, over the particles
                        DynamicLightRenderer.endScene();
                    }
                }
            } finally {
                if (substituted) {
                    PhotonGlobals.restore();
                }
            }
        }
    }

    /**
     * Whether {@code job} joins the OIT passes: its emitter lets it, it is no portal's part, its pipeline as authored
     * (the variants replace whatever blend a pass form would give it) has variants, and it reads no scene colour.
     */
    private static boolean joinsOit(DrawJob job) {
        // a portal's parts meet in its own stencil phase; a third party's type stays classic (resolveForeign)
        if (!job.oit() || job.portal() != null) {
            return false;
        }
        RenderPipeline pipeline;
        Collection<String> sceneSamplers;
        if (job instanceof Job cpu) {
            var info = PhotonRenderTypes.drawInfo(cpu.renderType());
            if (info == null) {
                return false;
            }
            var records = cpu.records();
            pipeline = records != null && records.pipeline() != null ? records.pipeline() : info.programs().main();
            sceneSamplers = info.bindings().sceneSamplers();
        } else {
            var instanced = (InstancedJob) job;
            pipeline = instanced.programs().main();
            sceneSamplers = instanced.bindings().sceneSamplers();
        }
        for (var name : sceneSamplers) {
            // a distortion bends what lies behind it, and in an OIT phase nothing translucent is behind it yet
            if (!isDepthSampler(name)) {
                return false;
            }
        }
        return PhotonOit.set(pipeline) != null;
    }

    /** {@code jobs} with the ones that draw alike side by side, in the order each kind first comes. */
    private static List<DrawJob> byState(List<DrawJob> jobs) {
        var kinds = new LinkedHashMap<Object, List<DrawJob>>();
        for (var job : jobs) {
            var kind = job instanceof Job cpu ? cpu.renderType() : ((InstancedJob) job).programs().main();
            kinds.computeIfAbsent(kind, key -> new ArrayList<>()).add(job);
        }
        var sorted = new ArrayList<DrawJob>(jobs.size());
        kinds.values().forEach(sorted::addAll);
        return sorted;
    }

    /** {@code stage}'s mask draws into this frame's CustomMask, when a pending effect reads it. No pass open. */
    private static void writeMask(Stage stage, @Nullable PostEffectStack maskStack) {
        var outputColor = PhotonRenderOutput.color();
        var depthTexture = PhotonRenderOutput.depth();
        if (stage.maskDraws.isEmpty() || outputColor == null || depthTexture == null) {
            return;
        }
        var scissor = PhotonRenderOutput.scissor(outputColor.getWidth(0), outputColor.getHeight(0));
        if (!PhotonRenderOutput.isEmpty(scissor)) {
            maskSubPass(stage, maskStack, outputColor, depthTexture, scissor);
        }
    }

    // ---- prepare: resolve jobs into draws -------------------------------------------------------

    /** Frees what {@code job} holds once its vertices are uploaded; closing a shared mesh again is harmless. */
    static void close(DrawJob job) {
        if (job instanceof Job cpu) {
            cpu.mesh().close();
            cpu.buffer().close();
        }
    }

    /** What the draws of {@code stage} are drawn as. */
    private static PassState passOf(PhotonStage stage) {
        return PremultipliedBlendPlan.isLayerStage(stage) ? PassState.LAYER : PassState.IN_PLACE;
    }

    /**
     * Sorts the jobs, merges adjacent CPU jobs into runs and uploads their vertices in one transient block. Each draw
     * takes {@code pass}'s form of its pipeline; a portal's draws go to the stage's portal phase as well, or only.
     * {@code byState}: for draws whose order doesn't matter, alike ones next to each other.
     */
    private static Stage resolve(List<DrawJob> jobs, PassState pass, boolean byState) {
        var stage = new Stage();
        if (jobs.isEmpty()) {
            return stage;
        }
        PhotonDrawOrder.sort(jobs, DrawJob::order, DrawJob::batch);
        if (byState) {
            jobs = byState(jobs);
        }
        var portalDraws = PortalPass.hasPortal(jobs) ? new ArrayList<Draw>() : null;

        // each mesh once, however many of a group's materials draw it
        var bases = new IdentityHashMap<MeshData, Integer>();
        var blocks = new ArrayList<ByteBuffer>();
        var uploaded = 0;
        for (var drawJob : jobs) {
            if (drawJob instanceof Job job && !bases.containsKey(job.mesh())) {
                bases.put(job.mesh(), uploaded);
                uploaded += job.mesh().drawState().vertexCount();
                blocks.add(job.mesh().vertexBuffer());
            }
        }
        var cpuVertices = blocks.isEmpty() ? null : PhotonUploads.vertices(blocks);

        var textureManager = Minecraft.getInstance().getTextureManager();
        // a group's records are uploaded once for its materials' draws
        var groupRecords = new IdentityHashMap<ByteBuffer, GpuBufferSlice>();
        for (int i = 0; i < jobs.size(); i++) {
            if (jobs.get(i) instanceof InstancedJob instanced) {
                var last = i;
                while (last + 1 < jobs.size() && jobs.get(last + 1) instanceof InstancedJob next
                        && sameInstancedDraw(instanced, next)) {
                    last++;
                }
                var stride = instanced.geometryKey().layout().strideFloats() * Float.BYTES;
                GpuBufferSlice records;
                int count;
                if (last == i) {
                    // the group's block once, whichever of its materials or sub-meshes draws a range of it
                    var geometry = instanced.geometry();
                    var block = groupRecords.computeIfAbsent(geometry.instances(),
                            staged -> PhotonUploads.records(List.of(staged)));
                    count = geometry.instanceCount();
                    records = block.slice((long) geometry.instanceFirst() * stride, (long) count * stride);
                } else {
                    // one draw of the run's instances, back to back
                    var runRecords = new ArrayList<ByteBuffer>(last - i + 1);
                    count = 0;
                    for (int j = i; j <= last; j++) {
                        var geometry = ((InstancedJob) jobs.get(j)).geometry();
                        runRecords.add(geometry.drawnInstances(stride));
                        count += geometry.instanceCount();
                    }
                    records = PhotonUploads.records(runRecords);
                }
                place(stage, pass, portalDraws, resolveInstanced(stage, instanced, records, count, textureManager));
                i = last;
                continue;
            }
            var job = (Job) jobs.get(i);
            var info = PhotonRenderTypes.drawInfo(job.renderType());
            var mode = job.mesh().drawState().primitiveTopology();
            int baseVertex = bases.get(job.mesh());
            var end = baseVertex + job.mesh().drawState().vertexCount();
            var indexCount = job.mesh().drawState().indexCount();
            // cross-emitter batching of contiguous meshes; strips and fans cannot be joined, nor jobs with records or
            // two passes
            while (!job.backFacesFirst() && job.records() == null
                    && i + 1 < jobs.size()
                    && jobs.get(i + 1) instanceof Job next
                    && !next.backFacesFirst() && next.records() == null
                    && next.renderType() == job.renderType()
                    && Objects.equals(next.mask(), job.mask())
                    && Objects.equals(next.portal(), job.portal())
                    && next.oit() == job.oit()
                    && !mode.connectedPrimitives
                    && bases.get(next.mesh()) == end) {
                i++;
                end += next.mesh().drawState().vertexCount();
                indexCount += next.mesh().drawState().indexCount();
            }
            if (cpuVertices != null && info != null) {
                var draw = resolveRun(stage, job, info, cpuVertices, baseVertex, indexCount, mode, textureManager);
                place(stage, pass, portalDraws, draw);
                if (job.mask() != null) {
                    stage.maskDraws.add(resolveMask(job.mask(), PhotonPipelines.mask(null, mode), draw,
                            new Vector3f()));
                }
            } else if (cpuVertices != null) {
                var draw = resolveForeign(stage, job, cpuVertices, baseVertex, indexCount, mode);
                if (draw != null) place(stage, pass, portalDraws, draw);
            }
        }
        if (portalDraws != null) {
            stage.portal = PortalPass.plan(portalDraws, pass);
        }
        return stage;
    }

    /**
     * A draw into the stage's draws in {@code pass}'s form, unless only its portal draws it; a portal's draw into the
     * portal phase as authored, which puts it in its part's form ({@link PortalPass#plan}).
     */
    private static void place(Stage stage, PassState pass, @Nullable List<Draw> portalDraws, Draw draw) {
        var portal = draw.portal();
        if (portal != null && portalDraws != null) {
            portalDraws.add(draw);
        }
        if (portal == null || !portal.portalOnly()) {
            stage.draws.add(draw.withPipeline(pass.pipeline(draw.pipeline())));
        }
    }

    /**
     * Whether {@code b} draws exactly as {@code a} does but for its instances: both are then one draw. Not a range of a
     * multi-mesh group ({@code PhotonInstanceBase} counts from its first record) nor a portal's part, which its phase
     * draws on its own.
     */
    private static boolean sameInstancedDraw(InstancedJob a, InstancedJob b) {
        var first = a.geometry();
        var second = b.geometry();
        return a.programs().main() == b.programs().main() && a.geometryKey().equals(b.geometryKey())
                && first.vertices() == second.vertices() && first.indices() == second.indices()
                && first.indexCount() == second.indexCount()
                // side records are fetched by gl_InstanceIndex from a block of their own
                && first.points() == null && second.points() == null && first.data() == null && second.data() == null
                && first.customData() == null && second.customData() == null
                && first.vat() == null && second.vat() == null
                && first.instanceFirst() == 0 && second.instanceFirst() == 0
                && Objects.equals(first.instanceInfo(), second.instanceInfo())
                && first.meshAttr() == second.meshAttr()
                && !a.backFacesFirst() && !b.backFacesFirst()
                && a.bindings().graph() == null && a.bindings().binder() == null
                && a.bindings().equals(b.bindings()) && a.positionOffset().equals(b.positionOffset())
                && Objects.equals(a.mask(), b.mask()) && a.oit() == b.oit()
                && a.portal() == null && b.portal() == null;
    }

    private static void needSequential(Stage stage, PrimitiveTopology topology, int indexCount,
                                       boolean reversed) {
        stage.sequentialIndexCounts.merge(topology, indexCount, Math::max);
        if (reversed) {
            stage.reversedIndexCounts.merge(topology, indexCount, Math::max);
        }
    }

    /**
     * The {@code PhotonCpuData} block of a records draw starting at {@code baseVertex}: verts per particle, the base
     * vertex, the record stride, the texture-sheet channels — MIRRORED IN particle.glsl.
     */
    private static GpuBufferSlice cpuDataBlock(CpuRecords records, int baseVertex) {
        var bytes = MemoryUtil.memCalloc(16);
        try {
            bytes.putInt(0, records.vertsPerParticle()).putInt(4, baseVertex)
                    .putInt(8, Math.max(1, records.dataTexels())).putInt(12, records.uvAnimMask());
            return PhotonUploads.block(bytes);
        } finally {
            MemoryUtil.memFree(bytes);
        }
    }

    private static List<BoundTexture> resolveTextures(Map<String, Identifier> textures,
                                                      TextureManager manager) {
        var bound = new ArrayList<BoundTexture>(textures.size());
        for (var entry : textures.entrySet()) {
            var texture = manager.getTexture(entry.getValue());
            bound.add(new BoundTexture(entry.getKey(), texture.getTextureView(), texture.getSampler()));
        }
        return bound;
    }

    /** A scene sampler reads the depth capture, or else the colour capture. */
    private static boolean isDepthSampler(String name) {
        return name.contains("Depth");
    }

    private static void noteSceneSamplers(Stage stage, RenderPipeline pipeline, List<String> sceneSamplers,
                                          boolean legacyDepth) {
        stage.needsSceneColor |= PhotonPipelines.isWireframe(pipeline);
        for (var name : sceneSamplers) {
            if (isDepthSampler(name)) {
                stage.needsSceneDepth = true;
                stage.needsLegacyDepth |= legacyDepth;
            } else {
                stage.needsSceneColor = true;
            }
        }
    }

    /** Custom-shader materials own no block but still declare it, so they bind the defaults. */
    static GpuBufferSlice materialSlice(RenderType renderType) {
        var slice = PhotonMaterialUniforms.sliceFor(renderType);
        return slice != null ? slice : PhotonMaterialUniforms.sliceFor(PhotonMaterialUniforms.Values.DEFAULT);
    }

    private static Draw resolveRun(Stage stage, Job job, PhotonRenderTypes.PhotonDrawInfo info,
                                   GpuBufferSlice vertices, int baseVertex, int indexCount, PrimitiveTopology mode,
                                   TextureManager manager) {
        var records = job.records();
        var pipeline = records != null && records.pipeline() != null ? records.pipeline() : info.programs().main();
        var graph = info.bindings().graph();
        if (graph != null) {
            graph.material().prepareUniforms();
        }
        var binder = info.bindings().binder();
        if (binder != null) {
            binder.prepare();
        }
        var custom = info.bindings().customUniforms();
        var draw = new Draw(pipeline,
                RenderSystem.getDynamicUniforms().writeTransform(RenderSystem.getModelViewMatrixCopy(),
                        new Vector4f(NO_MODULATION), new Vector3f(), new Matrix4f()),
                materialSlice(job.renderType()),
                custom == null ? null : custom.slice(),
                resolveTextures(info.bindings().textures(), manager), graph, binder,
                info.bindings().sceneSamplers(), info.bindings().legacyDepth(),
                vertices, null, null,
                records == null ? null : records.data(), records == null ? null : records.custom(),
                null, null, null, null,
                records == null ? null : cpuDataBlock(records, baseVertex),
                null, IndexType.INT, mode, indexCount, 1, baseVertex,
                job.backFacesFirst(), null, job.portal());
        needSequential(stage, mode, indexCount, job.backFacesFirst());
        noteSceneSamplers(stage, pipeline, info.bindings().sceneSamplers(), info.bindings().legacyDepth());
        return draw;
    }

    /** Third parties' render types already warned about, by name. */
    private static final Set<String> FOREIGN_FORMAT_WARNED = ConcurrentHashMap.newKeySet();

    /**
     * A third party's render type, drawn as its own draw would bind it ({@link RenderType#prepare}) but into Photon's
     * target and pass, in that pass's form like any draw ({@link PhotonPipelines#adopt}). Photon writes its own vertex
     * format whatever the type (1.21's contract), so a type built for another format is skipped, with a warning. It
     * stays out of the OIT passes ({@link #joinsOit}): drawn after their composite, as 1.21 drew it after the particles.
     */
    @Nullable
    private static Draw resolveForeign(Stage stage, Job job, GpuBufferSlice vertices, int baseVertex, int indexCount,
                                       PrimitiveTopology mode) {
        var renderType = job.renderType();
        if (!PhotonPipelines.PARTICLE_FORMAT.equals(renderType.format())) {
            if (FOREIGN_FORMAT_WARNED.add(renderType.toString())) {
                Photon.LOGGER.warn("Render type {} does not take Photon's particle vertex format; not drawn", renderType);
            }
            return null;
        }
        var prepared = renderType.prepare();
        var textures = new ArrayList<BoundTexture>(prepared.textures().size());
        for (var texture : prepared.textures()) {
            textures.add(new BoundTexture(texture.name(), texture.textureView(), texture.sampler()));
        }
        needSequential(stage, mode, indexCount, job.backFacesFirst());
        return new Draw(PhotonPipelines.adopt(prepared.pipeline()), prepared.dynamicTransforms(), null, null,
                textures, null, null, List.of(), false,
                vertices, null, null, null, null, null, null, null, null, null,
                null, IndexType.INT, mode, indexCount, 1, baseVertex,
                job.backFacesFirst(), null, job.portal());
    }

    private static Draw resolveInstanced(Stage stage, InstancedJob job, GpuBufferSlice instances, int instanceCount,
                                         TextureManager manager) {
        var pipeline = job.programs().main();
        var geometry = job.geometry();
        var graph = job.bindings().graph();
        if (graph != null) {
            graph.material().prepareUniforms();
        }
        var binder = job.bindings().binder();
        if (binder != null) {
            binder.prepare();
        }
        // ModelOffset: eye → render-origin delta for eye-relative trail/beam data (zero in-world)
        var transforms = RenderSystem.getDynamicUniforms().writeTransform(RenderSystem.getModelViewMatrixCopy(),
                new Vector4f(NO_MODULATION), new Vector3f(job.positionOffset()), new Matrix4f());
        var ownIndices = geometry.indices();
        var draw = new Draw(pipeline, transforms, job.bindings().materialSlice(), job.bindings().customSlice(),
                resolveTextures(job.bindings().textures(), manager), graph, binder, job.bindings().sceneSamplers(),
                job.bindings().legacyDepth(),
                geometry.vertices().slice(), instances,
                geometry.points(), geometry.data(), geometry.customData(), geometry.vat(), geometry.vatInfo(),
                geometry.instanceInfo(), geometry.meshAttr(),
                null, ownIndices, IndexType.INT, PrimitiveTopology.QUADS,
                geometry.indexCount(), instanceCount, 0,
                job.backFacesFirst(), geometry.reversedIndices(), job.portal());
        if (ownIndices == null) {
            needSequential(stage, PrimitiveTopology.QUADS, geometry.indexCount(), job.backFacesFirst());
        }
        noteSceneSamplers(stage, pipeline, job.bindings().sceneSamplers(), job.bindings().legacyDepth());
        if (job.mask() != null) {
            stage.maskDraws.add(resolveMask(job.mask(),
                    PhotonPipelines.mask(job.geometryKey(), PrimitiveTopology.QUADS), draw, job.positionOffset()));
        }
        return draw;
    }

    private static MaskDraw resolveMask(MaskWrite mask, RenderPipeline pipeline, Draw geometry,
                                        Vector3f positionOffset) {
        var id = mask.clipTexture() != null ? mask.clipTexture() : MissingTextureAtlasSprite.getLocation();
        var texture = Minecraft.getInstance().getTextureManager().getTexture(id);
        return new MaskDraw(pipeline,
                RenderSystem.getDynamicUniforms().writeTransform(RenderSystem.getModelViewMatrixCopy(),
                        new Vector4f(NO_MODULATION), new Vector3f(positionOffset), new Matrix4f()),
                PhotonMaskUniforms.sliceFor(mask),
                new BoundTexture("Sampler0", texture.getTextureView(), texture.getSampler()),
                geometry);
    }

    // ---- execute: draw one stage ------------------------------------------------------------------

    private static void drain(Stage stage, boolean bloomEnabled, @Nullable PostEffectStack stack,
                              boolean lastStage, boolean layerMode, boolean opaqueDepth) {
        var runChain = lastStage && stack != null && stack.wantsExecution();
        if (stage.isEmpty() && !runChain) {
            return;
        }
        var outputColor = PhotonRenderOutput.color();
        var depthTexture = PhotonRenderOutput.depth();
        if (outputColor == null || depthTexture == null) {
            return;
        }
        var scissor = PhotonRenderOutput.scissor(outputColor.getWidth(0), outputColor.getHeight(0));
        if (PhotonRenderOutput.isEmpty(scissor)) {
            return;
        }

        // whatever a lit draw binds must exist before a pass opens
        DynamicLightRenderer.ensureBindings();
        PhotonDrawTarget drawTarget = null;
        GpuTextureView colorTexture;
        if (layerMode) {
            var layer = PhotonFXLayer.acquire(outputColor.getWidth(0), outputColor.getHeight(0));
            layer.beginFrame();
            colorTexture = layer.view();
            if (opaqueDepth) {
                // LATE only: keeps water from slicing effects
                var snapshot = OpaqueDepthCapture.view(depthTexture);
                if (snapshot != null) {
                    depthTexture = snapshot;
                }
            }
        } else {
            drawTarget = PhotonDrawTarget.acquire(outputColor.getWidth(0), outputColor.getHeight(0));
            drawTarget.copyFrom(outputColor, scissor);
            colorTexture = drawTarget.view();
        }

        // pre-fx captures, from the output (in layer mode colorTexture is the empty layer). Under a shader pack the
        // output holds no world, so the layer samples the pack's colortex0 directly (HDR, no copy) — safe as every
        // draw here lands in the layer, merged after the last sample.
        GpuTextureView sceneColor = null;
        if (stage.needsSceneColor) {
            var pack = layerMode && IrisCompat.isUsingShaderPack() ? IrisCompat.resolveFrameTarget(true) : null;
            sceneColor = pack == null ? null : IrisCompat.sceneColor(pack);
            if (sceneColor == null) sceneColor = PhotonSceneCapture.captureColor(outputColor);
        }
        GpuTextureView sceneDepth = stage.needsSceneDepth ? PhotonSceneCapture.captureDepth(depthTexture) : null;
        // a declared sampler must always be bound, so fall back to stand-ins
        if (stage.needsSceneColor && sceneColor == null) sceneColor = PhotonSceneCapture.standInColor();
        GpuTextureView legacyDepth = null;
        if (stage.needsLegacyDepth) {
            legacyDepth = sceneDepth != null ? PhotonSceneCapture.legacyDepth(sceneDepth)
                    : PhotonSceneCapture.legacyStandInDepth();
        }
        if (stage.needsSceneDepth && sceneDepth == null) sceneDepth = PhotonSceneCapture.standInDepth();

        if (!stage.isEmpty()) {
            // stacked distortions add into the sum this drain bends — or, for the layer, the one bent once merged
            var distortions = layerMode ? StackedDistortion.LAYER : StackedDistortion.INLINE;
            var indices = Indices.of(stage);
            try {
                // the stencil portals first, over a depth-stencil of their own
                if (stage.portal != null) {
                    var color = sceneColor;
                    var depth = sceneDepth;
                    var legacy = legacyDepth;
                    PortalPass.run(stage.portal, colorTexture, depthTexture, sceneDepth, scissor,
                            (draws, target, portalDepth, interior) -> recordDraws(draws, indices, target,
                                    portalDepth, scissor, color, interior != null ? interior : depth,
                                    interior != null && legacy != null && draws.stream().anyMatch(Draw::legacyDepth)
                                            ? PhotonSceneCapture.legacyInteriorDepth(interior) : legacy,
                                    distortions));
                }
                recordDraws(stage.draws, indices, colorTexture, depthTexture, scissor, sceneColor, sceneDepth,
                        legacyDepth, distortions);
            } finally {
                IrisCompat.endSceneSampling();
            }
            // in place, the frame is bent once every effect is on it and before bloom sees it; the layer's
            // distortions bend after the layer is merged (PhotonPostFX.onLevelRenderComplete), with the frame
            if (!layerMode) {
                StackedDistortion.INLINE.bend(colorTexture, depthTexture, scissor);
            }
        }

        Consumer<GpuTextureView> bloomStep = !bloomEnabled || stage.isEmpty() ? null : target -> {
            var bloom = PhotonBloom.acquire(target.getWidth(0), target.getHeight(0));
            bloom.run(target);
        };

        var mask = maskSubPass(stage, stack, colorTexture, depthTexture, scissor);

        if (runChain) {
            // bloom runs inside the chain at priority 0
            var inputs = RenderGraphExecutor.FrameInputs.of(colorTexture, depthTexture);
            if (mask != null) {
                inputs = inputs.withMask(mask.colorView(), mask.depthView());
            }
            var chain = stack.consumeAndExecute(inputs, bloomStep);
            if (chain != null) {
                SceneBlit.writeBack(chain, colorTexture);
            }
        } else if (bloomStep != null) {
            bloomStep.accept(colorTexture);
        }

        if (drawTarget != null) {
            drawTarget.compositeTo(outputColor, scissor);
        }
    }

    /** Indices resolved before any pass opens: getting them may grow (and upload) a buffer. */
    private record Indices(Map<PrimitiveTopology, GpuBuffer> sequential, Map<PrimitiveTopology, IndexType> types,
                           Map<PrimitiveTopology, GpuBuffer> reversed) {
        static Indices of(Stage stage) {
            var sequential = new EnumMap<PrimitiveTopology, GpuBuffer>(PrimitiveTopology.class);
            var types = new EnumMap<PrimitiveTopology, IndexType>(PrimitiveTopology.class);
            stage.sequentialIndexCounts.forEach((topology, count) -> {
                var autoIndices = RenderSystem.getSequentialBuffer(topology);
                sequential.put(topology, autoIndices.getBuffer(count));
                types.put(topology, autoIndices.type());
            });
            var reversed = new EnumMap<PrimitiveTopology, GpuBuffer>(PrimitiveTopology.class);
            stage.reversedIndexCounts.forEach((topology, count) -> {
                var buffer = PhotonReversedIndices.sequential(topology, count);
                if (buffer != null) reversed.put(topology, buffer);
            });
            return new Indices(sequential, types, reversed);
        }
    }

    /**
     * One pass per run of draws sharing the vertex-binding count (a pass cannot drop a binding) and the colour
     * target: stacked distortions draw into the sum, against {@code depthTexture}; a fringing one's twins then draw
     * again into the fringe sum, in a pass of their own — one colour target a pass, where 1.21 wrote both at once.
     * The twin declares what the stacked pipeline does, so it binds the same way.
     */
    private static void recordDraws(List<Draw> draws, Indices indices, GpuTextureView colorTexture,
                                    GpuTextureView depthTexture, ScissorState scissor,
                                    @Nullable GpuTextureView sceneColor, @Nullable GpuTextureView sceneDepth,
                                    @Nullable GpuTextureView legacyDepth,
                                    StackedDistortion.Accumulator distortions) {
        var scene = new SceneViews(sceneColor, sceneDepth, legacyDepth);
        var index = 0;
        while (index < draws.size()) {
            var first = draws.get(index);
            var start = index;
            while (index < draws.size() && draws.get(index).sharesPass(first)) index++;
            var run = draws.subList(start, index);
            if (!first.stacked()) {
                recordPass("Photon fx", run, colorTexture, depthTexture, scissor, indices, scene);
                continue;
            }
            // the sums are made and cleared before their first pass opens
            var width = colorTexture.getWidth(0);
            var height = colorTexture.getHeight(0);
            var offsets = distortions.target(width, height);
            recordPass("Photon fx (stacked distortion)", run, offsets, depthTexture, scissor, indices, scene);
            var twins = new ArrayList<Draw>();
            for (var draw : run) {
                var twin = StackedDistortion.fringeOf(draw.pipeline());
                if (twin != null) twins.add(draw.withPipeline(twin));
            }
            if (!twins.isEmpty()) {
                var fringe = distortions.fringeTarget(width, height);
                if (fringe != null) {
                    recordPass("Photon fx (distortion fringe)", twins, fringe, depthTexture, scissor, indices, scene);
                }
            }
        }
    }

    private record SceneViews(@Nullable GpuTextureView color, @Nullable GpuTextureView depth,
                              @Nullable GpuTextureView legacyDepth) {
    }

    private static void recordPass(String label, List<Draw> draws, GpuTextureView target,
                                   GpuTextureView depthTexture, ScissorState scissor, Indices indices,
                                   SceneViews scene) {
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                () -> label, target, Optional.empty(), depthTexture, OptionalDouble.empty())) {
            PhotonRenderStats.pass();
            if (scissor.enabled()) {
                pass.enableScissor(scissor.x(), scissor.y(), scissor.width(), scissor.height());
            }
            RenderSystem.bindDefaultUniforms(pass);
            recordInto(pass, draws, indices, Draw::pipeline, scene.color(), scene.depth(), scene.legacyDepth(), true,
                    false);
        }
    }

    /**
     * {@code draws} into {@code pass}, each through {@code pipelineOf(draw)} (its own pipeline, or an OIT variant;
     * null skips it). {@code dropInstances}: the pass mixes draws with and without an instance stream (vanilla's).
     */
    private static int recordInto(RenderPass pass, List<Draw> draws, Indices indices,
                                   Function<Draw, RenderPipeline> pipelineOf,
                                   @Nullable GpuTextureView sceneColor, @Nullable GpuTextureView sceneDepth,
                                   @Nullable GpuTextureView legacyDepth, boolean observe, boolean dropInstances) {
        var lightmap = Minecraft.getInstance().gameRenderer.lightmap();
        var lightmapSampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        var engine = PhotonEngineUniforms.currentSlice();
        var legacyEngine = PhotonEngineUniforms.legacySlice();
        var captureSampler = PhotonSceneCapture.sampler();
        var recorded = 0;
        for (var draw : draws) {
            var pipeline = pipelineOf.apply(draw);
            var compiled = pipeline == null ? null : PhotonPipelines.compiled(pipeline);
            if (compiled == null) {
                continue; // reported where it failed; the frame goes on without it
            }
            if (observe && drawObserver != null) {
                drawObserver.accept(draw.pipeline(), draw.cpuData() != null);
            }
            if (dropInstances && draw.instances() == null) {
                pass.setVertexBuffer(1, null);
            }
            pass.setPipeline(compiled);
            PhotonRenderStats.bind();
            pass.setUniform("DynamicTransforms", draw.transforms());
            if (draw.material() != null) {
                pass.setUniform(PhotonMaterialUniforms.UBO_NAME, draw.material());
            }
            // legacy shaders get the inverse projection matching their legacy depth
            var drawEngine = draw.legacyDepth() ? legacyEngine : engine;
            if (drawEngine != null) {
                pass.setUniform(PhotonEngineUniforms.UBO_NAME, drawEngine);
            }
            if (draw.custom() != null) {
                pass.setUniform(PhotonCustomUniforms.UBO_NAME, draw.custom());
            }
            bindSideBuffers(pass, draw);
            // the lightmap first: a third party's render type may bind its own Sampler2
            pass.setUniform("Sampler2", lightmap, lightmapSampler);
            for (var bound : draw.textures()) {
                pass.setUniform(bound.sampler(), bound.view(), bound.samplerState());
            }
            if (draw.graph() != null) {
                draw.graph().material().bindCustomUniforms(pass);
            }
            if (draw.binder() != null) {
                draw.binder().bind(pass);
            }
            if (PhotonPipelines.isLit(draw.pipeline())) {
                DynamicLightRenderer.bindLights(pass);
            }
            // after bindCustomUniforms, which binds the renamed scene samplers to the missing texture
            if (sceneColor != null && draw.wireframe()) {
                pass.setUniform("SamplerSceneColor", sceneColor, captureSampler);
            }
            for (var name : draw.sceneSamplers()) {
                var view = isDepthSampler(name)
                        ? (draw.legacyDepth() ? legacyDepth : sceneDepth)
                        : sceneColor;
                if (view != null) {
                    pass.setUniform(name, view, captureSampler);
                }
            }
            drawGeometry(pass, draw, pipeline, indices);
            recorded++;
        }
        return recorded;
    }

    private static void bindSideBuffers(RenderPass pass, Draw draw) {
        if (draw.cpuData() != null) {
            pass.setUniform(PhotonPipelines.CPU_DATA_BLOCK, draw.cpuData());
        }
        if (draw.points() != null) {
            pass.setUniform("PhotonPoints", draw.points());
        }
        if (draw.data() != null) {
            pass.setUniform("PhotonData", draw.data());
        }
        if (draw.customData() != null) {
            pass.setUniform("PhotonCustomData", draw.customData());
        }
        if (draw.vat() != null && draw.vatInfo() != null) {
            pass.setUniform("PhotonVat", draw.vat());
            pass.setUniform(PhotonVatUniforms.UBO_NAME, draw.vatInfo());
        }
        if (draw.instanceInfo() != null) {
            pass.setUniform(PhotonInstanceUniforms.BLOCK, draw.instanceInfo());
        }
        if (draw.meshAttr() != null) {
            pass.setUniform(PhotonPipelines.MESH_ATTR, draw.meshAttr());
        }
    }

    /**
     * A back-faces-first draw goes twice, through the reversed winding first: a pipeline only says whether to cull,
     * never which face, so the back faces are drawn as front ones of the same triangles wound the other way.
     * {@code pipeline} is the one bound for the draw (its own, or the mask sub-pass's).
     */
    private static void drawGeometry(RenderPass pass, Draw draw, RenderPipeline pipeline, Indices indices) {
        pass.setVertexBuffer(0, draw.vertices());
        if (draw.instances() != null) {
            pass.setVertexBuffer(1, draw.instances());
        }
        if (draw.backFacesFirst()) {
            var reversed = draw.indices() != null ? draw.reversedIndices()
                    : indices.reversed().get(draw.sequentialTopology());
            if (reversed != null) {
                // same layout, so everything bound stays bound across the switch
                var back = PhotonPipelines.reversedWinding(pipeline);
                var backCompiled = back == pipeline ? null : PhotonPipelines.compiled(back);
                if (back == pipeline || backCompiled != null) {
                    if (backCompiled != null) pass.setPipeline(backCompiled);
                    pass.setIndexBuffer(reversed, IndexType.INT);
                    drawIndexed(pass, draw);
                    var front = backCompiled == null ? null : PhotonPipelines.compiled(pipeline);
                    if (front != null) pass.setPipeline(front);
                }
            }
        }
        if (draw.indices() != null) {
            pass.setIndexBuffer(draw.indices(), draw.indexType());
        } else {
            pass.setIndexBuffer(indices.sequential().get(draw.sequentialTopology()),
                    indices.types().get(draw.sequentialTopology()));
        }
        drawIndexed(pass, draw);
    }

    private static void drawIndexed(RenderPass pass, Draw draw) {
        PhotonRenderStats.draw();
        // firstInstance stays 0: GL's gl_InstanceID ignores it, Vulkan's gl_InstanceIndex includes it
        pass.drawIndexed(draw.indexCount(), draw.instanceCount(), 0, draw.baseVertex(), 0);
    }

    /**
     * Redraws flagged draws as flat group ids into {@link PhotonMaskTarget}; skipped unless a pending effect
     * reads the mask. Returns the target when it holds this frame's mask.
     */
    @Nullable
    private static PhotonMaskTarget maskSubPass(Stage stage, @Nullable PostEffectStack maskStack,
                                                GpuTextureView colorTexture, GpuTextureView depthTexture,
                                                ScissorState scissor) {
        if (maskStack == null || !maskStack.hasPendingMaskConsumer() || stage.maskDraws.isEmpty()) {
            // an earlier stage may have written it
            return PhotonMaskTarget.writtenThisFrame(colorTexture.getWidth(0), colorTexture.getHeight(0));
        }
        var target = PhotonMaskTarget.acquire(colorTexture.getWidth(0), colorTexture.getHeight(0), depthTexture);
        var indices = Indices.of(stage);
        // cleared by the frame's first mask pass
        var clear = target.takeClear() ? Optional.<Vector4fc>of(new Vector4f(0, 0, 0, 0))
                : Optional.<Vector4fc>empty();
        var index = 0;
        while (index < stage.maskDraws.size()) {
            var bindings = stage.maskDraws.get(index).geometry().vertexBindings();
            try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                    () -> "Photon custom mask", target.colorView(), clear, target.depthView(),
                    OptionalDouble.empty())) {
                PhotonRenderStats.pass();
                clear = Optional.empty();
                if (scissor.enabled()) {
                    pass.enableScissor(scissor.x(), scissor.y(), scissor.width(), scissor.height());
                }
                RenderSystem.bindDefaultUniforms(pass);
                while (index < stage.maskDraws.size()
                        && stage.maskDraws.get(index).geometry().vertexBindings() == bindings) {
                    var draw = stage.maskDraws.get(index++);
                    var compiled = PhotonPipelines.compiled(draw.pipeline());
                    if (compiled == null) continue;
                    pass.setPipeline(compiled);
                    pass.setUniform("DynamicTransforms", draw.transforms());
                    pass.setUniform(PhotonMaskUniforms.UBO_NAME, draw.block());
                    pass.setUniform(draw.clip().sampler(), draw.clip().view(), draw.clip().samplerState());
                    bindSideBuffers(pass, draw.geometry());
                    drawGeometry(pass, draw.geometry(), draw.pipeline(), indices);
                }
            }
        }
        target.markWritten();
        return target;
    }

    // ---- the layer merge --------------------------------------------------------------------------

    private static long outputSize() {
        var output = PhotonRenderOutput.color();
        return output == null ? 0 : ((long) output.getWidth(0) << 32) | (output.getHeight(0) & 0xFFFFFFFFL);
    }

    /**
     * Merges the frame's FX layer into the pack's particle colortex, or parks it for the post-level seam
     * ({@link FXCompositeMode#LATE}, {@code AFTER_PACK}).
     */
    private static void finishLayer(long size) {
        var layer = PhotonFXLayer.inUse((int) (size >>> 32), (int) size);
        if (layer == null) {
            return;
        }
        var frame = IrisCompat.isUsingShaderPack() ? IrisCompat.resolveFrameTarget(true) : null;
        if (frame != null && frame.compositeMode() == IrisCompositeMode.DISABLED) {
            return;
        }
        var packTarget = frame == null ? null : irisCompositeTarget(frame);
        if (packTarget != null) {
            layer.compositeTo(packTarget.view(), packTarget.writeAlpha());
        } else {
            PhotonDeferredLayer.park(layer);
        }
    }

    private record PackTarget(GpuTextureView view, boolean writeAlpha) {
    }

    /** Bloom this frame's FX layer of {@code size}, if anything drew into it. */
    private static void bloomLayer(long size) {
        var layer = PhotonFXLayer.inUse((int) (size >>> 32), (int) size);
        if (layer == null) {
            return;
        }
        var view = layer.view();
        PhotonBloom.acquire(view.getWidth(0), view.getHeight(0)).run(view);
    }

    /** Null holds the layer back for the post-level seam; only these two modes name a colour buffer. */
    @Nullable
    private static PackTarget irisCompositeTarget(IrisFrameTarget frame) {
        if (!frame.canComposite()) return null;
        var mode = frame.compositeMode();
        if (mode != IrisCompositeMode.PREMULTIPLIED_ACCUM && mode != IrisCompositeMode.SCENE_REPLACE) {
            return null;
        }
        var view = IrisCompat.compositeTarget(frame);
        return view == null ? null : new PackTarget(view, !frame.primaryIsSceneColor());
    }
}
