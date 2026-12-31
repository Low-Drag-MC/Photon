package com.lowdragmc.photon.client.gameobject.emitter.renderpipeline;

import com.lowdragmc.lowdraglib2.client.shader.HDRTarget;
import com.lowdragmc.lowdraglib2.math.PositionedRect;
import com.lowdragmc.photon.PhotonConfig;
import com.lowdragmc.photon.client.PhotonParticleManager;
import com.lowdragmc.photon.client.compat.iris.IrisCompat;
import com.lowdragmc.photon.client.compat.iris.IrisCompositeMode;
import com.lowdragmc.photon.client.compat.iris.IrisFrameTarget;
import com.lowdragmc.photon.client.gameobject.FXObject;
import com.lowdragmc.photon.client.gameobject.SortingGroupObject;
import com.lowdragmc.photon.client.gameobject.emitter.Emitter;
import com.lowdragmc.photon.client.gameobject.emitter.data.PortalRole;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.particle.renderer.ParticleSorter;
import com.lowdragmc.photon.client.postfx.graph.TargetFormat;
import com.lowdragmc.photon.client.postfx.runtime.FormatTarget;
import com.lowdragmc.photon.client.postfx.runtime.PostEffectStack;
import com.lowdragmc.photon.client.postfx.runtime.SceneBlit;
import com.lowdragmc.photon.client.postprocessing.PhotonPostProcessing;
import com.lowdragmc.photon.client.vfx.data.VFXScene;
import com.lowdragmc.photon.client.vfx.runtime.VFXScheduler;
import com.lowdragmc.photon.gui.editor.view.scene.SceneView;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import lombok.Getter;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

import javax.annotation.Nonnull;
import java.util.*;
import com.lowdragmc.lowdraglib2.gui.ui.rendering.UISurface;

public class RenderPassPipeline extends BufferBuilder {
    @Getter
    private final ByteBufferBuilder sortingBuffer;

    // runtime
    @Getter
    private SceneView.DrawMode drawMode = SceneView.DrawMode.DRAW;
    /** True while the wireframe overlay sub-pass is drawing (WIREFRAME, or the second pass of BOTH). */
    @Getter
    private boolean wireframeSubPass = false;
    /** True while the custom-mask sub-pass is drawing (flagged passes redraw flat mask ids). */
    @Getter
    private boolean maskSubPass = false;
    /** True while portal masks draw their coverage, see {@link PortalStencil}. */
    @Getter
    private boolean portalCoverage = false;
    /** True while portal contents draw: the scene depth they sample is the portal's. */
    private boolean portalContent = false;
    /** CustomMask/CustomDepth target (SCENE_SAMPLER-style pipeline static): lazily created only
     *  while any pass writes a mask; R8 color (the id encoding is 8-bit by design — 1 byte/px)
     *  with its OWN depth, pre-filled from the scene. */
    @Nullable
    private static com.lowdragmc.photon.client.postfx.runtime.FormatTarget MASK_TARGET;
    /** This frame's mask textures for the post-effect chain (-1 = no mask was written). */
    @Getter
    private static int maskColorTexture = -1;
    @Getter
    private static int maskDepthTexture = -1;
    /** Whose frame it belongs to: the world and an editor's scene are drawn one after the other. */
    @Nullable
    private static PostEffectStack maskStack;
    @Nullable
    @Getter
    private static RenderPassPipeline current = null;
    /** The shader pack's resolved particle-stage layout for this build, null on the plain path. */
    @Nullable
    @Getter
    private IrisFrameTarget irisTarget;
    /** The framebuffer + viewport the pack had bound when it handed us the particle pass. */
    private int entryFramebuffer;
    private PositionedRect entryViewport = PositionedRect.of(0, 0, 0, 0);
    /** Identity of the Iris depth texture currently attached to {@link #DRAW_TARGET}: texture id,
     *  Iris' buffer version, and the framebuffer it was attached to (a resize builds a new one and
     *  silently re-attaches the target's own depth). */
    private static int attachedDepthTexture = -1;
    private static int attachedDepthVersion = -1;
    private static int attachedDepthFramebuffer = -1;
    /** The accumulated {@link FXCompositeMode#LATE} layer waiting to be composited onto the finished frame
     *  ({@code null} = nothing pending). */
    @Nullable
    private static RenderTarget pendingLateLayer = null;
    private static boolean pendingLateBloom = false;
    private static boolean lateLayerStarted = false;
    /** Whether anything is in that layer yet. */
    private static boolean lateLayerDrawn = false;
    public record DrawKey(PhotonFXRenderPass pass, List<SortingGroupObject> groups, @Nullable Emitter unbatchedOwner) {
    }

    public static final class DrawBucket {
        public final DrawKey key;
        public final Queue<IParticle> particles;
        public final int submissionOrder;
        @Nullable
        public final Vector3f representativePos;

        public DrawBucket(DrawKey key, Queue<IParticle> particles, int submissionOrder, @Nullable Vector3f representativePos) {
            this.key = key;
            this.particles = particles;
            this.submissionOrder = submissionOrder;
            this.representativePos = representativePos;
        }
    }

    private final Map<DrawKey, DrawBucket> buckets = new LinkedHashMap<>();
    private int nextSubmissionOrder = 0;
    private List<DrawBucket> sortedAll = List.of();
    private List<DrawBucket> activeGroup = List.of();
    @Nullable
    private List<DrawBucket> lateGroup;
    /** True while the group being drawn accumulates into the standalone late layer. */
    private boolean lateLayer = false;
    /** True while this build draws into {@link PackLayer}. */
    private boolean packLayer = false;
    /** The scene a held build reads, see {@link PackLayer#hold}; 0 while none draws. */
    private int heldScene;
    /** Something was drawn into the layer since {@link #SCENE_SAMPLER} got the two of them together. */
    private boolean heldSceneStale;
    @Getter
    private Camera camera;
    @Getter
    private float partialTicks;
    private double sortOriginX, sortOriginZ;
    /** Whichever of {@link #INLINE_TARGET} / {@link #LATE_TARGET} the group currently drawing uses. */
    @Getter
    private static HDRTarget DRAW_TARGET;
    /** In-place accumulator: a working copy of the frame on the plain path, the pack's premultiplied
     *  accumulator under Iris. */
    @Nullable
    private static HDRTarget INLINE_TARGET;
    /**
     * The standalone {@link FXCompositeMode#LATE} layer — deliberately a SEPARATE target from
     * {@link #INLINE_TARGET}, not a reuse of it.
     *
     * <p>Vanilla's Fabulous branch renders every particle type in ONE
     * {@code particleEngine.render(..., type -> true)} call, and {@code
     * ClientHooks.makeParticleRenderTypeComparator} orders modded types by
     * {@code System.identityHashCode} — so Photon's opaque queue can build <b>after</b> its
     * translucent one, arbitrarily, per JVM run. Sharing one target meant that opaque build's
     * {@code copyColorFrom(mainTarget)} overwrote the already-parked late layer with a copy of the
     * whole frame, which was then blended back over the frame at composite time.
     */
    @Nullable
    private static HDRTarget LATE_TARGET;
    private static boolean IS_INLINE_TARGET_DIRTY = true;
    private static boolean IS_LATE_TARGET_DIRTY = true;
    @Nullable
    private static HDRTarget SCENE_SAMPLER;
    private static boolean IS_SCENE_SAMPLER_DIRTY = true;
    /** Full-screen scene copies taken since launch. The copy is pull-based (see
     *  {@link #getSceneSamplers()}); this is how {@code soft_particle} states that a frame wanting none
     *  takes none. */
    private static int sceneSamplerCopies;

    /**
     * What the bucket order needs besides the buckets: the eye, the view direction under an orthographic
     * projection (where distance means depth), and each sorting group's rank, the earliest submission of
     * any bucket inside it.
     */
    public record SortFrame(@Nullable Vector3f eye, @Nullable Vector3f orthographicForward,
                            Map<SortingGroupObject, Integer> groupRank) {
        public static SortFrame of(Collection<DrawBucket> buckets, @Nullable Vector3f eye,
                                   @Nullable Vector3f orthographicForward) {
            var rank = new IdentityHashMap<SortingGroupObject, Integer>();
            for (var bucket : buckets) {
                for (var group : bucket.key.groups) {
                    rank.merge(group, bucket.submissionOrder, Math::min);
                }
            }
            return new SortFrame(eye, orthographicForward, rank);
        }

        float distance(@Nullable Vector3f pos) {
            if (eye == null || pos == null) return 0f;
            float distance = orthographicForward != null
                    ? (pos.x - eye.x) * orthographicForward.x + (pos.y - eye.y) * orthographicForward.y
                            + (pos.z - eye.z) * orthographicForward.z
                    : pos.distance(eye);
            return Float.isFinite(distance) ? distance : 0f;
        }
    }

    /**
     * The draw order, a tree walk: two buckets compare by their two ancestors (sorting groups, or the
     * buckets themselves) just below the deepest group they share. Siblings order by sorting layer, then
     * order in layer, then unsorted before sorted, the sorted ones (sort-by-distance buckets and every
     * sorting group) farthest first, and finally by submission.
     *
     * <p>⚠️ Every key is a property of one sibling alone, never of the pair, which keeps this transitive.
     * Unsorted buckets never look at a distance, so one emitter opting into distance sorting cannot
     * reorder anything else.</p>
     */
    public static int compareBuckets(DrawBucket a, DrawBucket b, SortFrame frame) {
        return compareBuckets(a, b, frame, 0, 0);
    }

    /**
     * {@link #compareBuckets(DrawBucket, DrawBucket, SortFrame)} for a frame whose eye and bucket positions are relative
     * to {@code (originX, 0, originZ)}, which keeps far-away distances exact; sorting groups are placed there too.
     */
    public static int compareBuckets(DrawBucket a, DrawBucket b, SortFrame frame, double originX, double originZ) {
        if (a == b) return 0;
        var ga = a.key.groups;
        var gb = b.key.groups;
        int minDepth = Math.min(ga.size(), gb.size());
        int d = 0;
        while (d < minDepth && ga.get(d) == gb.get(d)) {
            d++;
        }
        var groupA = d < ga.size() ? ga.get(d) : null;
        var groupB = d < gb.size() ? gb.get(d) : null;

        int cmp = Integer.compare(groupA != null ? groupA.getSortingLayer() : a.key.pass.sortingLayer(),
                groupB != null ? groupB.getSortingLayer() : b.key.pass.sortingLayer());
        if (cmp != 0) return cmp;
        cmp = Integer.compare(groupA != null ? groupA.getOrderInLayer() : a.key.pass.layerOrder(),
                groupB != null ? groupB.getOrderInLayer() : b.key.pass.layerOrder());
        if (cmp != 0) return cmp;

        boolean sortedA = groupA != null || a.key.pass.isSortByDistance();
        boolean sortedB = groupB != null || b.key.pass.isSortByDistance();
        if (sortedA != sortedB) return sortedA ? 1 : -1;
        if (sortedA) {
            cmp = Float.compare(sortDistance(b, groupB, frame, originX, originZ), sortDistance(a, groupA, frame, originX, originZ));
            if (cmp != 0) return cmp;
        }
        return Integer.compare(rank(a, groupA, frame), rank(b, groupB, frame));
    }

    private static float sortDistance(DrawBucket bucket, @Nullable SortingGroupObject group, SortFrame frame,
                                      double originX, double originZ) {
        if (group != null) return frame.distance(sortPosition(group, originX, originZ));
        float fudge = bucket.key.pass.sortingFudge();
        return frame.distance(bucket.representativePos) + (Float.isFinite(fudge) ? fudge : 0f);
    }

    private static Vector3f sortPosition(FXObject object, double originX, double originZ) {
        if (originX == 0 && originZ == 0 && object.isFxOriginZero()) return object.transform().position();
        var world = object.getWorldPosition(new Vector3d());
        return new Vector3f((float) (world.x - originX), (float) world.y, (float) (world.z - originZ));
    }

    private static int rank(DrawBucket bucket, @Nullable SortingGroupObject group, SortFrame frame) {
        return group != null ? frame.groupRank.getOrDefault(group, Integer.MAX_VALUE) : bucket.submissionOrder;
    }

    public RenderPassPipeline(ByteBufferBuilder sortingBuffer) {
        super(sortingBuffer, VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
        this.sortingBuffer = sortingBuffer;
    }

    /**
     * Whether the draws in this build go into a transparent premultiplied accumulator rather than
     * straight onto the scene — true on the shader-pack path and on the {@link FXCompositeMode#LATE}
     * path, and never during the mask sub-pass (that one writes flat ids into its own R8 target,
     * where coverage is meaningless).
     *
     * @see PremultipliedBlendPlan
     */
    public boolean isPremultipliedAccumulation() {
        return (irisTarget != null || lateLayer) && !maskSubPass;
    }

    @Override
    public @Nullable MeshData build() {
        if (buckets.isEmpty()) {
            clearRenderingState();
            return null;
        }
        // The shadow pass re-runs world geometry into a different framebuffer, at a different
        // resolution, with a different projection. Nothing we resolve or draw would be valid there,
        // and writing into the pack's shadow map is actively harmful.
        if (IrisCompat.isShadowPass()) {
            clearRenderingState();
            return null;
        }
        // Resolve BEFORE anything binds a framebuffer: resolution goes through Iris' ShaderMap, so
        // it does not depend on MC's main target still being bound (which is what the shader-getter
        // override keys off).
        irisTarget = IrisCompat.resolveFrameTarget(this == ParticleQueueRenderType.TRANSLUCENT_QUEUE.pipeline);
        if (irisTarget != null && !irisTarget.canComposite()) {
            clearRenderingState();
            irisTarget = null;
            return null;
        }
        packLayer = irisTarget != null && irisTarget.compositeMode() == IrisCompositeMode.AFTER_PACK;
        current = this;
        var mode = PhotonParticleManager.getDrawMode();
        drawMode = mode == null ? SceneView.DrawMode.DRAW : mode;

        sortedAll = buildSortedEntries();
        for (var bucket : sortedAll) {
            bucket.key.pass.prepare(bucket.particles, camera);
        }
        VFXScheduler.flush(camera, sceneSoFar());
        var inlineGroup = routePasses();
        if (irisTarget != null || lateGroup != null) {
            // Only the deferring paths hand the framebuffer back; capturing this when the write-back
            // is going to bind MC's main target anyway would cost a synchronous glGet and three
            // allocations per build for nothing.
            entryFramebuffer = GlStateManager.getBoundFramebuffer();
            entryViewport = PositionedRect.of(GlStateManager.Viewport.x(), GlStateManager.Viewport.y(),
                    GlStateManager.Viewport.width(), GlStateManager.Viewport.height());
        }
        // A throwing pass must not latch the pipeline into a half-built state: `lateLayer` stuck true
        // would send the NEXT build down the layer path with a stale depth attachment, a stuck
        // `current` would keep every material reading a dead pipeline, and — worst of the three — our
        // own framebuffer would still be bound, so the whole rest of the level render would land in
        // it. (That is exactly what the missing-water bug looked like.) The frame is lost either way;
        // the point is that the frame after it is not.
        boolean completed = false;
        try {
            if (packLayer && (PackLayer.isHolding() || sortedAll.stream().anyMatch(RenderPassPipeline::readsSceneColor))) {
                holdBuild();
            } else {
                if (!inlineGroup.isEmpty()) {
                    renderGroup(inlineGroup, false, lateGroup == null);
                }
                if (lateGroup != null) {
                    renderGroup(lateGroup, true, true);
                }
            }
            completed = true;
        } finally {
            if (!completed) {
                UISurface.currentTarget().bindWrite(true);
                GL11.glCullFace(GL11.GL_BACK);
                RenderSystem.blendEquation(GL14.GL_FUNC_ADD);
            }
            clearRenderingState();
            current = null;
        }
        return null;
    }

    /** Whether it needs the scene's colours, which a pack only has once its own passes have lit them. */
    private static boolean readsSceneColor(DrawBucket bucket) {
        if (bucket.particles.isEmpty()) return false;
        if (bucket.key.pass.readsSceneColor()) return true;
        boolean distortionStacks = !drawsOnlyInPortalPhase(bucket.key.pass);
        for (var setting : bucket.key.pass.renderer.getMaterials()) {
            if (setting.getMaterial().readsSceneColor(distortionStacks)) return true;
        }
        return false;
    }

    /**
     * Leaves this build to {@link PackLayer}, which has it drawn once there is a lit scene. All of it, for its passes lie
     * over each other in their order. The pack's depth is taken now, before the hand is drawn into it, and once more by
     * a later build: what the pack drew in between hides these too.
     */
    private void holdBuild() {
        beforeRendering();
        var held = sortedAll;
        var pack = irisTarget;
        var camera = this.camera;
        float partialTicks = this.partialTicks;
        var drawMode = this.drawMode;
        PackLayer.hold((layer, scene) -> {
            sortedAll = held;
            irisTarget = pack;
            packLayer = true;
            this.camera = camera;
            this.partialTicks = partialTicks;
            this.drawMode = drawMode;
            drawHeld(layer, scene);
        });
        compositeToShaderPack();
    }

    private void drawHeld(HDRTarget layer, int scene) {
        current = this;
        heldScene = scene;
        DRAW_TARGET = layer;
        try {
            layer.bindWrite(true);
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            IS_SCENE_SAMPLER_DIRTY = true;
            heldSceneStale = true;
            drawGroup(sortedAll, true);
        } finally {
            heldScene = 0;
            irisTarget = null;
            clearRenderingState();
            current = null;
            GL11.glCullFace(GL11.GL_BACK);
            RenderSystem.blendEquation(GL14.GL_FUNC_ADD);
            Minecraft.getInstance().gameRenderer.lightTexture().turnOffLightLayer();
            // Iris looks at which RenderTarget was bound last to tell whether the game is drawing its world
            UISurface.currentTarget().bindWrite(false);
        }
    }

    private List<DrawBucket> buildSortedEntries() {
        var list = new ArrayList<>(buckets.values());
        if (list.size() <= 1) return list;
        var eye = camera != null ? sortEye() : null;
        var orthographicForward = camera != null && ParticleSorter.isOrthographic(RenderSystem.getProjectionMatrix())
                ? new Vector3f(camera.getLookVector()) : null;
        var frame = SortFrame.of(list, eye, orthographicForward);
        double originX = sortOriginX, originZ = sortOriginZ;
        list.sort((a, b) -> compareBuckets(a, b, frame, originX, originZ));
        return list;
    }

    /**
     * Split this build's passes between the in-place path and the late-composited layer, returning
     * the in-place group and stashing the other in {@link #lateGroup}.
     *
     * <p>Both lists are views onto {@link #sortedAll}, which stays the union — the mask sub-pass is a
     * per-emitter concept and has to see every pass at once. The common cases (all late, or all
     * in-place) reuse {@code sortedAll} directly rather than allocating.
     */
    private List<DrawBucket> routePasses() {
        lateGroup = null;
        // Under a shader pack there is nothing to split TO: every pass already accumulates into one
        // layer, and unreproducible blends are approximated rather than rerouted.
        if (irisTarget != null || !isLateCapablePipeline()) return sortedAll;

        // a portal's masks and contents share one stencil, so they go together: late only if all can
        boolean portalsLate = true;
        for (var bucket : sortedAll) {
            if (!bucket.particles.isEmpty() && bucket.key.pass.renderer.isPortal() && !isLatePass(bucket.key.pass)) {
                portalsLate = false;
                break;
            }
        }
        boolean anyInline = false;
        boolean anyLate = false;
        for (var bucket : sortedAll) {
            // an empty queue draws nothing; letting it vote would allocate and composite a blank
            // layer, and would keep the depth snapshot armed, for a pass with no particles in it
            if (bucket.particles.isEmpty()) continue;
            if (routesLate(bucket.key.pass, portalsLate)) anyLate = true; else anyInline = true;
            if (anyInline && anyLate) break;
        }
        if (!anyLate) return sortedAll;
        // Something wants the layer, so keep the snapshot coming even when the global default is
        // VANILLA. Recorded BEFORE the availability check on purpose: that is what arms the capture
        // for an emitter-level override, which would otherwise never get a snapshot to route into.
        OpaqueDepthCapture.demand();
        // No snapshot this frame means no depth to test against — anything drawn into the layer
        // would float in front of the terrain. Fall back rather than render something visibly broken.
        if (!OpaqueDepthCapture.hasCaptureThisFrame()) return sortedAll;
        if (!anyInline) {
            lateGroup = sortedAll;
            return List.of();
        }
        var inline = new ArrayList<DrawBucket>(sortedAll.size());
        var late = new ArrayList<DrawBucket>(sortedAll.size());
        for (var bucket : sortedAll) {
            (routesLate(bucket.key.pass, portalsLate) ? late : inline).add(bucket);
        }
        lateGroup = late;
        return inline;
    }

    /**
     * Whether an FX layer is still owed a composite this frame — queued for this very build, or
     * already parked by an earlier one. The post-effect chain has to wait for it either way.
     */
    private boolean deferChainToComposite() {
        return lateGroup != null || isLateLayerPending();
    }

    /** Whether a late layer is structurally possible for this pipeline (ignoring whether a snapshot
     *  actually exists this frame — {@link #routePasses()} checks that after recording demand). */
    private boolean isLateCapablePipeline() {
        // The editor scene draws into a sub-viewport of a screen: it has no clouds and no water to
        // be wrecked by, and no after-renderLevel seam to composite from, so the layer would simply
        // never land. Keep it on the path it has always used.
        if (PhotonParticleManager.getRenderingManager() != null) return false;
        // Opaque-layer FX render in the "solid particles" slot, BEFORE the translucent chunk layer
        // (NeoForge moved them there for MC-161917), so their ordering against water is already
        // right and they write depth like vanilla's opaque particle sheets do.
        return this == ParticleQueueRenderType.TRANSLUCENT_QUEUE.pipeline;
    }

    /**
     * Whether {@code pass} may join the late layer: it has to ask for it, and every one of its
     * materials has to survive premultiplied accumulation exactly. A pass that blends against the
     * destination colour (multiply, min/max) cannot — its backdrop would be transparent black — so
     * it keeps drawing in place, with the vanilla artefacts, rather than being silently approximated.
     */
    private static boolean routesLate(PhotonFXRenderPass pass, boolean portalsLate) {
        return pass.renderer.isPortal() ? portalsLate : isLatePass(pass);
    }

    private static boolean isLatePass(PhotonFXRenderPass pass) {
        return pass.renderer.getCompositeMode().resolve() == FXCompositeMode.LATE
                && PremultipliedBlendPlan.areLayerSafe(pass.renderer.getMaterials());
    }

    /**
     * Draw one routing group start to finish: prepare its target, run the shaded/wireframe
     * sub-passes, and hand the result on (write-back, pack composite, or park).
     *
     * @param lastGroup whether the mask sub-pass — which covers ALL of this build's passes, not just
     *                  this group — should run here. It has to happen before {@link #afterRendering}
     *                  consumes the draw target, and under a shader pack before the composite
     *                  releases Iris' depth/colour lock.
     */
    private void renderGroup(List<DrawBucket> group, boolean late, boolean lastGroup) {
        lateLayer = late;
        beforeRendering();
        // the draw target was freshly prepared -> stale sampler. The late path has to set the flag
        // directly: markSceneSamplerDirty() deliberately swallows it there (see its javadoc), but
        // the first sample of a build still needs a fresh copy of the frame.
        if (late) {
            IS_SCENE_SAMPLER_DIRTY = true;
        } else {
            markSceneSamplerDirty();
        }
        drawGroup(group, lastGroup);
        afterRendering();
    }

    /** The sub-passes of a routing group, into the target that is bound. */
    private void drawGroup(List<DrawBucket> group, boolean lastGroup) {
        activeGroup = group;
        RenderSystem.setShader(GameRenderer::getParticleShader);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

        // shaded sub-pass (DRAW and BOTH)
        if (drawMode != SceneView.DrawMode.WIREFRAME) {
            wireframeSubPass = false;
            renderPortals();
            renderQueuedPasses();
            // in place, the working copy is bent once every effect is on it; the late/after-pack paths bend at their composite
            if (!lateLayer && irisTarget == null) StackedDistortion.bend(DRAW_TARGET, depthOf(DRAW_TARGET));
        }
        // wireframe overlay sub-pass (WIREFRAME and BOTH): global polygon LINE mode + the inverse
        // material draws each mesh as inverted-color lines over the (optional) shaded pass.
        if (drawMode != SceneView.DrawMode.DRAW) {
            wireframeSubPass = true;
            GL30.glPolygonMode(GL30.GL_FRONT_AND_BACK, GL30.GL_LINE);
            GL30.glEnable(GL30.GL_POLYGON_OFFSET_LINE);
            GL30.glPolygonOffset(-1.0f, -1.0f);
            renderQueuedPasses();
            GL30.glPolygonOffset(0f, 0f);
            GL30.glDisable(GL30.GL_POLYGON_OFFSET_LINE);
            GL30.glPolygonMode(GL30.GL_FRONT_AND_BACK, GL30.GL_FILL);
            wireframeSubPass = false;
        }

        if (lastGroup) {
            activeGroup = sortedAll;
            renderMaskSubPass();
            activeGroup = group;
        }
    }

    /**
     * CustomMask/CustomDepth (Unreal CustomDepth/Stencil-style, no GL stencil): redraw every
     * flagged pass into MASK_TARGET as a flat mask id. The target carries its own depth,
     * pre-filled from the scene so occlusion clips the mask AND flagged passes write their own
     * depth (= custom depth) without touching the main depth buffer. Skipped entirely — no
     * target, no draws — while nothing is flagged.
     */
    private void renderMaskSubPass() {
        boolean anyMask = false;
        for (var bucket : sortedAll) {
            if (!bucket.particles.isEmpty() && bucket.key.pass.renderer.isWriteCustomMask()) {
                anyMask = true;
                break;
            }
        }
        if (!anyMask) return;
        // demand-driven: flagged emitters cost nothing unless some pending effect this frame
        // actually reads the mask (MaskFilter request / Custom Mask input / the editor mask view)
        if (!PostEffectStack.currentSink().hasPendingMaskConsumer()) return;
        // clear() rebinds with a full-target viewport — preserve the current one (the editor
        // scene renders in a sub-viewport and the mask must stay pixel-aligned with it)
        int viewportX = GlStateManager.Viewport.x();
        int viewportY = GlStateManager.Viewport.y();
        int viewportWidth = GlStateManager.Viewport.width();
        int viewportHeight = GlStateManager.Viewport.height();
        clearMask(PostEffectStack.currentSink(), DRAW_TARGET.width, DRAW_TARGET.height);
        // Whatever depth the FX themselves were clipped against — the live scene depth in place, the
        // opaque-only snapshot on the late path — so the mask lines up with what is on screen instead
        // of being cut by a water surface the effect is allowed to draw through.
        MASK_TARGET.copyDepthFrom(DRAW_TARGET);
        MASK_TARGET.bindWrite(false);
        RenderSystem.viewport(viewportX, viewportY, viewportWidth, viewportHeight);
        maskSubPass = true;
        renderQueuedPasses();
        maskSubPass = false;
        DRAW_TARGET.bindWrite(false);
    }

    private static void clearMask(PostEffectStack stack, int width, int height) {
        if (MASK_TARGET == null) {
            MASK_TARGET = new FormatTarget(width, height, GL11.GL_LINEAR, TargetFormat.R8, true);
        } else if (MASK_TARGET.width != width || MASK_TARGET.height != height) {
            MASK_TARGET.resize(width, height, Minecraft.ON_OSX);
        }
        MASK_TARGET.setClearColor(0f, 0f, 0f, 0f);
        MASK_TARGET.clear(Minecraft.ON_OSX);
        maskColorTexture = MASK_TARGET.getColorTextureId();
        maskDepthTexture = MASK_TARGET.getDepthTextureId();
        maskStack = stack;
    }

    /** The mask of this frame with whatever the passes have written, an empty one when that is nothing. It has a depth of its own. */
    public static HDRTarget maskTarget(PostEffectStack stack, int width, int height) {
        if (maskColorTexture == -1 || maskStack != stack) clearMask(stack, width, height);
        return MASK_TARGET;
    }

    /** The depth the build tests against: the attached scene depth, or the target's own. */
    private static int depthOf(HDRTarget target) {
        return target.hasOtherAttachedDepthTexture() ? target.getAttachedDepthTexture() : target.getDepthTextureId();
    }

    /** The target the current build draws into; null outside a build. */
    @Nullable
    public static HDRTarget drawTarget() {
        return current == null ? null : DRAW_TARGET;
    }

    /** Whether a screen distortion drawing now can add itself to {@link StackedDistortion}: under a pack only
     *  for {@link IrisCompositeMode#AFTER_PACK}, where a finished picture is there to be bent. */
    public boolean supportsStackedDistortion() {
        return (irisTarget == null || irisTarget.compositeMode() == IrisCompositeMode.AFTER_PACK)
                && !maskSubPass && !wireframeSubPass && !PortalStencil.isActive();
    }

    /** Frame boundary: mask textures are only valid for the frame their sub-pass ran in — a
     *  no-particle frame must not feed post effects last frame's (stale) mask. */
    public static void clearFrameMask() {
        maskColorTexture = -1;
        maskDepthTexture = -1;
        // a frame that produced a deferred layer but never reached the composite hook (screenshot
        // paths, a cancelled level render) must not leak it into the next frame
        pendingLateLayer = null;
        lateLayerStarted = false;
        PackLayer.endFrame();
        StackedDistortion.endFrame();
        PortalStencil.endFrame();
        // likewise the opaque depth snapshot: a frame that never reached AFTER_BLOCK_ENTITIES must
        // not depth-test this frame's FX against last frame's geometry
        OpaqueDepthCapture.endFrame();
    }

    /** Draw the active group's render passes once for the current sub-pass. The queues are iterated
     * (not drained), so this can safely run twice for {@link SceneView.DrawMode#BOTH}. */
    private void renderQueuedPasses() {
        for (var bucket : activeGroup) {
            var renderPass = bucket.key.pass;
            var particleQueue = bucket.particles;
            if (particleQueue.isEmpty()) continue;
            // drawn by renderPortals; the wireframe and the mask sub-pass take them like any other pass
            if (!wireframeSubPass && !maskSubPass && drawsOnlyInPortalPhase(renderPass)) continue;
            if (drawBucket(bucket)) {
                // only a pass that wrote pixels can change what a later scene-sampling
                // material sees; skipping the mark avoids a redundant scene re-copy
                markSceneSamplerDirty();
            }
        }
    }

    private boolean drawBucket(DrawBucket bucket) {
        // the mask and the wireframe are drawn with materials of their own, and the mask into another target
        if (heldScene != 0 && heldSceneStale && !maskSubPass && !wireframeSubPass && readsSceneColor(bucket)) {
            updateHeldScene();
        }
        var renderPass = bucket.key.pass;
        renderPass.prepareStatus(this);
        var drewSomething = renderPass.drawParticles(this, bucket.particles, camera, partialTicks);
        renderPass.releaseStatus(this);
        return drewSomething;
    }

    private static boolean drawsOnlyInPortalPhase(PhotonFXRenderPass pass) {
        return pass.renderer.isPortal() && pass.renderer.getPortalRole() != PortalRole.MASK;
    }

    private static String portalGroupOf(PhotonFXRenderPass pass) {
        var group = pass.renderer.getPortalGroup();
        return group == null || group.isBlank() ? "default" : group;
    }

    /**
     * The stencil portals of the active group, before its other passes. Masks are drawn into a coverage
     * target per group and cutoff, which opens their portal in the stencil; then the contents that show
     * around the portals; then, with the depth inside the portals pushed to the far plane, the contents
     * that show through them. A visible mask draws again with the other passes, over what it opened.
     *
     * <p>Costs nothing while no portal pass has particles.</p>
     */
    private void renderPortals() {
        boolean any = false;
        for (var bucket : activeGroup) {
            if (!bucket.particles.isEmpty() && bucket.key.pass.renderer.isPortal()) {
                any = true;
                break;
            }
        }
        if (!any) return;
        if (!PortalStencil.begin(DRAW_TARGET, depthOf(DRAW_TARGET))) return;
        try {
            var batches = new ArrayList<List<DrawBucket>>();
            for (var bucket : activeGroup) {
                var pass = bucket.key.pass;
                if (bucket.particles.isEmpty() || !pass.renderer.isPortal() || !pass.renderer.getPortalRole().isMask()) continue;
                List<DrawBucket> batch = null;
                for (var candidate : batches) {
                    var first = candidate.getFirst().key.pass;
                    if (portalGroupOf(first).equals(portalGroupOf(pass))
                            && first.renderer.getPortalCutoff() == pass.renderer.getPortalCutoff()) {
                        batch = candidate;
                        break;
                    }
                }
                if (batch == null) batches.add(batch = new ArrayList<>());
                batch.add(bucket);
            }
            var ids = new HashMap<String, Integer>();
            for (var batch : batches) {
                var first = batch.getFirst().key.pass;
                var group = portalGroupOf(first);
                Integer id = ids.get(group);
                if (id == null) {
                    // 8 stencil bits
                    if (ids.size() >= 255) continue;
                    ids.put(group, id = ids.size() + 1);
                }
                PortalStencil.beginCoverage();
                portalCoverage = true;
                boolean drew = false;
                for (var bucket : batch) {
                    drew |= drawBucket(bucket);
                }
                portalCoverage = false;
                PortalStencil.endCoverage(id, Math.max(0f, first.renderer.getPortalCutoff()), drew);
            }

            portalContent = true;
            boolean inside = false;
            for (var bucket : activeGroup) {
                var pass = bucket.key.pass;
                if (bucket.particles.isEmpty() || !pass.renderer.isPortal()) continue;
                var role = pass.renderer.getPortalRole();
                if (role == PortalRole.INSIDE) {
                    inside |= ids.containsKey(portalGroupOf(pass));
                } else if (role == PortalRole.OUTSIDE) {
                    Integer id = ids.get(portalGroupOf(pass));
                    // no portal of its group open this frame: all of it is outside
                    PortalStencil.restrict(id == null ? GL11.GL_ALWAYS : GL11.GL_NOTEQUAL, id == null ? 0 : id);
                    drawContent(bucket);
                }
            }
            if (inside) {
                PortalStencil.sinkInteriors();
                for (var bucket : activeGroup) {
                    var pass = bucket.key.pass;
                    if (bucket.particles.isEmpty() || !pass.renderer.isPortal()
                            || pass.renderer.getPortalRole() != PortalRole.INSIDE) continue;
                    Integer id = ids.get(portalGroupOf(pass));
                    if (id == null) continue;
                    PortalStencil.restrict(GL11.GL_EQUAL, id);
                    drawContent(bucket);
                }
            }
        } finally {
            portalCoverage = false;
            portalContent = false;
            PortalStencil.end(DRAW_TARGET);
        }
    }

    private void drawContent(DrawBucket bucket) {
        if (drawBucket(bucket)) {
            markSceneSamplerDirty();
            PortalStencil.markInteriorDirty();
        }
    }

    /** Binds what the build draws into: {@link #DRAW_TARGET}, or the portal framebuffer while portals draw. */
    public static void bindDrawing() {
        if (PortalStencil.isActive()) {
            PortalStencil.rebind();
        } else if (DRAW_TARGET != null) {
            DRAW_TARGET.bindWrite(false);
        }
    }

    /**
     * Whether Photon's own bloom should run on this build's FX layer.
     *
     * <p>Under a pack it depends on where the layer ends up. When we composite into the pack's own
     * colour target the pack's bloom chain will process our FX along with everything else, so ours
     * would double up — off unless explicitly asked for. When it goes over the finished frame
     * instead ({@link IrisCompositeMode#AFTER_PACK}) the pack never sees those pixels, so
     * <b>nothing</b> would bloom them; ours is the only bloom they can get. A {@link PackLayer}
     * that ends up in the pack's picture does without, whatever this says.
     */
    private boolean wantsBloom() {
        if (!PhotonParticleManager.isSceneBloomEnabled() || !PhotonConfig.INSTANCE.enableBloom.get()) {
            return false;
        }
        if (irisTarget == null) return true;
        return irisTarget.compositeMode() == IrisCompositeMode.AFTER_PACK
                || PhotonConfig.INSTANCE.enableBloomWithIrisShader.get();
    }

    private void beforeRendering() {
        // Size the accumulator to whatever we will composite ONTO, because the composite is a
        // texelFetch at matching resolution:
        //  - into the pack's own target -> the pack's buffer size. Render scale (TAAU) and
        //    per-buffer `size.buffer.colortexN` make that differ from MC's window, and a mismatch
        //    shows up as FX that do not line up with the scene.
        //  - AFTER_PACK -> MC's main target, for that is what the layer covers, over the finished
        //    frame or stretched over the pack's picture.
        var mainTarget = UISurface.currentTarget();
        boolean packSized = irisTarget != null && !packLayer;
        int width = packSized ? irisTarget.width() : mainTarget.width;
        int height = packSized ? irisTarget.height() : mainTarget.height;
        if (!packLayer && (irisTarget == null || wantsBloom())) {
            PhotonPostProcessing.prepareTarget(width, height);
        }
        prepareTarget(width, height); // ends bound to DRAW_TARGET
    }

    public static HDRTarget resize(@Nullable HDRTarget target, int width, int height, boolean useDepth) {
        return resize(target, width, height, useDepth, false);
    }

    /**
     * Allocate or re-shape a target, <b>leaving the bound framebuffer and the viewport exactly as they
     * were</b>.
     *
     * <p>That guarantee is the whole point of routing allocation through here: creating or resizing an
     * {@link HDRTarget} binds it and sets the viewport to its own size (ctor → {@code createBuffers} →
     * {@code clear} → {@code bindWrite(true)}). Callers allocate in the middle of a draw — the bloom
     * pyramid mid-frame, the scene sampler mid particle pass, the editor preview inside a sub-viewport —
     * and a leaked binding or a leaked mip-sized viewport silently redirects everything drawn after it
     * (that is how the clouds ended up in the backbuffer). Only allocation frames pay for the restore.
     */
    public static HDRTarget resize(@Nullable HDRTarget target, int width, int height, boolean useDepth, boolean forceResize) {
        if (target != null && !forceResize && target.width == width && target.height == height) {
            return target; // no allocation, nothing to restore
        }
        int framebuffer = GlStateManager.getBoundFramebuffer();
        int viewportX = GlStateManager.Viewport.x();
        int viewportY = GlStateManager.Viewport.y();
        int viewportWidth = GlStateManager.Viewport.width();
        int viewportHeight = GlStateManager.Viewport.height();
        if (target == null) {
            target = new HDRTarget(width, height, GL11.GL_LINEAR, useDepth);
            target.setClearColor(0.0f, 0.0f, 0.0f, 0.0f);
        } else {
            target.resize(width, height, Minecraft.ON_OSX);
        }
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
        RenderSystem.viewport(viewportX, viewportY, viewportWidth, viewportHeight);
        return target;
    }

    public static void markDrawTargetDirty() {
        IS_INLINE_TARGET_DIRTY = true;
        IS_LATE_TARGET_DIRTY = true;
    }

    private void prepareTarget(int width, int height) {
        if (irisTarget != null) IrisCompat.settleBlendFunc();
        if (lateLayer) {
            LATE_TARGET = resize(LATE_TARGET, width, height, true, IS_LATE_TARGET_DIRTY);
            IS_LATE_TARGET_DIRTY = false;
            DRAW_TARGET = LATE_TARGET;
            prepareLateAccumulator();
            return;
        }
        if (packLayer) {
            DRAW_TARGET = PackLayer.begin(irisTarget, width, height, this == ParticleQueueRenderType.OPAQUE_QUEUE.pipeline);
            IS_SCENE_SAMPLER_DIRTY = true;
            return;
        }
        INLINE_TARGET = resize(INLINE_TARGET, width, height, true, IS_INLINE_TARGET_DIRTY);
        IS_INLINE_TARGET_DIRTY = false;
        DRAW_TARGET = INLINE_TARGET;
        if (irisTarget != null) {
            prepareIrisAccumulator();
            return;
        }
        // No shader pack: DRAW_TARGET is a working copy of the frame, so the write-back can replace.
        var mainTarget = UISurface.currentTarget();
        DRAW_TARGET.copyColorFrom(mainTarget);
        // always: the name of a freed texture is given out again, so the same name does not mean the same depth
        DRAW_TARGET.attachDepthBuffer(mainTarget);
        // this path owns the attachment now; the pack path must re-attach when it takes over again
        attachedDepthTexture = -1;
        DRAW_TARGET.bindWrite(false);
    }

    /**
     * Set {@link #DRAW_TARGET} up as a <b>standalone premultiplied FX layer</b> for
     * {@link FXCompositeMode#LATE} — the plain-path twin of {@link #prepareIrisAccumulator()}.
     *
     * <p>Two departures from the in-place path, and both are the whole point:
     *
     * <ul>
     *   <li><b>Not seeded from the frame.</b> The layer is composited with
     *       {@code ONE / ONE_MINUS_SRC_ALPHA} long after the clouds and weather have been drawn; a
     *       working copy of the frame would replace them instead of blending over them. What Photon
     *       owns here is the FX layer, not the picture.</li>
     *   <li><b>Depth comes from {@link OpaqueDepthCapture}</b>, not the live buffer, so the
     *       translucent chunk layer cannot reject fragments behind it. Depth <i>writes</i> then land
     *       in that throwaway snapshot, which is why a material may keep {@code depthMask} on for
     *       FX-vs-FX occlusion without leaking into the clouds and hand drawn after us.</li>
     * </ul>
     */
    private void prepareLateAccumulator() {
        int depthTexture = OpaqueDepthCapture.depthTexture();
        // A resize resets HDRTarget's own attachedDepthTexture to -1 in createBuffers, so this also
        // covers "the target was rebuilt and silently went back to its own depth buffer". The Iris
        // attachment statics are deliberately NOT touched: they track INLINE_TARGET, which this path
        // never binds.
        if (depthTexture != 0 && (!DRAW_TARGET.hasOtherAttachedDepthTexture()
                || DRAW_TARGET.getAttachedDepthTexture() != depthTexture)) {
            DRAW_TARGET.attachDepthBuffer(depthTexture);
        }
        DRAW_TARGET.bindWrite(false);
        // Colour only — RenderTarget.clear would wipe the depth attachment, i.e. the opaque snapshot
        // we are about to test against. One clear per frame: both queues share the pending layer.
        if (!lateLayerStarted) {
            GlStateManager._colorMask(true, true, true, true);
            GlStateManager._clearColor(0f, 0f, 0f, 0f);
            GlStateManager._clear(GL11.GL_COLOR_BUFFER_BIT, Minecraft.ON_OSX);
            lateLayerDrawn = false;
        }
        lateLayerStarted = true;
    }

    /**
     * Set {@link #DRAW_TARGET} up as a <b>transparent premultiplied accumulator</b> for the shader-pack
     * path — deliberately NOT seeded from the pack's buffer.
     *
     * <p>Copying it is what the old code did, and it is only meaningful when the pack's particle
     * program writes the scene colour (BSL, Complementary). On a deferred pack that buffer is the
     * translucent layer, cleared to zero every frame — copying it gives black, and replacing it
     * afterwards throws away the water and weather already accumulated there. What Photon actually
     * owns is the FX <i>layer</i>; building it standalone and letting
     * {@code SceneBlit.compositePremultipliedToBound} blend it in reproduces exactly what the pack's
     * own translucent programs do, and works the same whether the target is the scene or an
     * accumulator.
     *
     * <p>Depth is shared with the pack (occlusion against the real scene) but never cleared:
     * {@code RenderTarget.clear} would clear the depth attachment too, i.e. wipe the pack's
     * {@code depthtex0}. Hence the explicit colour-only clear.
     */
    private void prepareIrisAccumulator() {
        assert irisTarget != null;
        int depthTexture = irisTarget.depthTexture();
        if (depthTexture != 0 && (attachedDepthTexture != depthTexture
                || attachedDepthVersion != irisTarget.depthBufferVersion()
                || attachedDepthFramebuffer != DRAW_TARGET.frameBufferId)) {
            DRAW_TARGET.attachDepthBuffer(depthTexture);
            attachedDepthTexture = depthTexture;
            attachedDepthVersion = irisTarget.depthBufferVersion();
            attachedDepthFramebuffer = DRAW_TARGET.frameBufferId;
        }
        DRAW_TARGET.bindWrite(false);
        RenderSystem.viewport(entryViewport.position.x, entryViewport.position.y,
                entryViewport.size.width, entryViewport.size.height);
        GlStateManager._colorMask(true, true, true, true);
        GlStateManager._clearColor(0f, 0f, 0f, 0f);
        GlStateManager._clear(GL11.GL_COLOR_BUFFER_BIT, Minecraft.ON_OSX);
    }

    private void afterRendering() {
        if (irisTarget != null) {
            compositeToShaderPack();
            return;
        }
        if (lateLayer) {
            parkLateLayer();
            return;
        }
        var mainTarget = UISurface.currentTarget();
        var lastViewport = PositionedRect.of(GlStateManager.Viewport.x(), GlStateManager.Viewport.y(), GlStateManager.Viewport.width(), GlStateManager.Viewport.height());
        var background = UISurface.currentTarget();
        var hasDifferentViewPort = lastViewport.position.x != 0 ||
                lastViewport.position.y != 0 ||
                lastViewport.size.width != background.width ||
                lastViewport.size.height != background.height;
        // setup view port
        if (hasDifferentViewPort) {
            RenderSystem.viewport(0, 0, background.width, background.height);
        }

        var doBloom = wantsBloom();
        // Bloom and the custom effect chain want DIFFERENT timing, and the opaque/translucent queues
        // own separate pipelines that may both build in one frame:
        //
        //  - BLOOM must run on EVERY build. It is an HDR effect, and DRAW_TARGET (RGBA16F) is the only
        //    place this build's overbright exists: writing back to the main target (RGBA8) clamps it to
        //    1, and the bright pass keeps only luma > Threshold (1 by default). So a build that skips
        //    bloom can never get it back — its highlights are already gone by the next build.
        //  - THE EFFECT CHAIN must run once, on the LAST build. Effects are whole-frame image
        //    operations; running them per build applies them twice.
        //
        // Treating both the same is what broke this: whichever queue built first consumed the frame,
        // so a single opaque particle could take the bloom away from every translucent one.
        //
        // A late layer moves the chain again: it is composited after renderLevel returns, so
        // consuming here would post-process a frame that does not contain those FX yet.
        RenderTarget outputTarget = isLastBuildThisFrame() && !deferChainToComposite()
                ? PostEffectStack.currentSink().consumeAndExecute(DRAW_TARGET, doBloom)
                : (doBloom ? PhotonPostProcessing.postTarget(DRAW_TARGET) : DRAW_TARGET);

        // a sub-viewport means this scene is embedded inside a larger frame (the editor scene view):
        // the chain processed the whole frame, but the write-back must not touch pixels outside the
        // viewport — UI drawn before the scene would get post-processed too
        int[] uiScissorBox = null;
        if (hasDifferentViewPort) {
            uiScissorBox = new int[4];
            GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, uiScissorBox);
            RenderSystem.enableScissor(lastViewport.position.x, lastViewport.position.y,
                    lastViewport.size.width, lastViewport.size.height);
        }

        SceneBlit.writeBack(outputTarget, mainTarget);

        // restore the UI clip state the scene render suspended (the box outlives the disabled test)
        if (uiScissorBox != null) {
            RenderSystem.disableScissor();
            GlStateManager._scissorBox(uiScissorBox[0], uiScissorBox[1], uiScissorBox[2], uiScissorBox[3]);
        }

        // restore view port
        if (hasDifferentViewPort){
            RenderSystem.viewport(lastViewport.position.x, lastViewport.position.y, lastViewport.size.width, lastViewport.size.height);
        }

        RenderSystem.setShader(GameRenderer::getParticleShader);
    }

    /**
     * Park the finished {@link FXCompositeMode#LATE} layer for
     * {@link #compositePendingLateLayer()}. Nothing is written to the frame here — that is the
     * entire point of the mode, the layer has to wait until the clouds and weather are down.
     *
     * <p>Restoring the entry binding is not optional: {@code DRAW_TARGET.bindWrite} left our own
     * framebuffer active, and everything vanilla draws after the particle pass (clouds, weather, the
     * world border, later the hand and HUD) would otherwise land in the FX layer. It goes back to the
     * framebuffer we were <i>handed</i> rather than to MC's main target, because in Fabulous the
     * particle pass runs with {@code particlesTarget} bound — vanilla particles queued behind ours
     * still have to land there.
     */
    private void parkLateLayer() {
        pendingLateLayer = DRAW_TARGET;
        pendingLateBloom = wantsBloom();
        restoreEntryState();
    }

    /**
     * Hand the accumulated FX layer to the shader pack.
     *
     * <p>Three things here are load-bearing:
     *
     * <ul>
     *   <li><b>MC's main render target is never bound.</b> Iris only overrides shaders while
     *       {@code isMainBound}, and binding the main target is what re-arms the depth/colour lock
     *       that silently swallows every write. Keeping our own {@code RenderTarget} bound until the
     *       composite is what makes the whole path work without fighting Iris.</li>
     *   <li>The composite goes through a <b>private single-attachment framebuffer</b>, so the pack's
     *       other draw buffers (normals, specular, …) are never written with undefined values.</li>
     *   <li>Neither Photon's bloom nor its post-effect chain runs here. FX now live in the pack's own
     *       translucent layer, so the pack's bloom/DOF/tonemap already apply to them; Photon's bloom
     *       would double up and would destroy the coverage alpha the composite depends on. The
     *       custom chain runs later, after the pack's final pass.</li>
     * </ul>
     */
    private void compositeToShaderPack() {
        assert irisTarget != null;
        // Defensive: a lock leaked from elsewhere would make the composite a no-op with no other
        // symptom than "the FX vanished".
        if (IrisCompat.isDepthColorLocked()) {
            IrisCompat.degrade("LOCK", "Iris held the depth/colour lock at composite time; released it");
            IrisCompat.unlockDepthColorIfLocked();
        }
        if (packLayer) {
            // Nothing to write yet: it goes into the pack's picture later, or over the finished frame.
            PackLayer.submit(wantsBloom());
            restoreEntryState();
            irisTarget = null;
            current = null;
            return;
        }

        int compositeFramebuffer = IrisCompat.compositeFramebuffer(irisTarget);
        if (compositeFramebuffer != 0) {
            int colorTexture = bloomedColorOf(DRAW_TARGET, wantsBloom());
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, compositeFramebuffer);
            RenderSystem.viewport(entryViewport.position.x, entryViewport.position.y,
                    entryViewport.size.width, entryViewport.size.height);
            // Write alpha only into a translucent accumulator, whose alpha IS the coverage the pack
            // blends with. A scene-colour target's alpha is either absent or the pack's own data.
            SceneBlit.compositePremultipliedToBound(colorTexture, DRAW_TARGET.getColorTextureId(),
                    !irisTarget.primaryIsSceneColor());
        }

        restoreEntryState();
        irisTarget = null;
        current = null;
    }

    /**
     * The texture the composite should read <b>colour</b> from: the bloom result when bloom is on,
     * the layer itself otherwise. Coverage always stays with the layer — the bloom chain ends on an
     * opaque alpha, which would destroy the coverage the premultiplied composite depends on.
     *
     * <p>Must be called <b>before</b> the destination framebuffer is bound: the bloom chain binds
     * its own targets and would otherwise leave the wrong one active for the composite.
     */
    private static int bloomedColorOf(RenderTarget layer, boolean bloom) {
        return bloom
                ? PhotonPostProcessing.postTarget(layer).getColorTextureId()
                : layer.getColorTextureId();
    }

    /**
     * Hand the pack back exactly the framebuffer and viewport it gave us.
     *
     * <p>Through {@code bindWrite} when that is MC's main target: Iris tracks {@code isMainBound}
     * from {@code RenderTarget.bindWrite} alone, and our own {@code DRAW_TARGET.bindWrite} set it
     * false. Restoring with a raw GL bind would leave it false for the rest of the frame, silently
     * switching Iris' shader override off for the hand, weather and everything after us. Safe here
     * and not earlier: no foreign shader is applied after this point, so the depth/colour lock is
     * not re-armed.
     */
    private void restoreEntryState() {
        var mainTarget = UISurface.currentTarget();
        if (entryFramebuffer == mainTarget.frameBufferId) {
            mainTarget.bindWrite(false);
        } else {
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, entryFramebuffer);
        }
        RenderSystem.viewport(entryViewport.position.x, entryViewport.position.y,
                entryViewport.size.width, entryViewport.size.height);
        RenderSystem.setShader(GameRenderer::getParticleShader);
    }

    /** Whether a build has parked a {@link FXCompositeMode#LATE} layer that still has to be composited this frame. */
    public static boolean isLateLayerPending() {
        return pendingLateLayer != null;
    }

    /**
     * Composite the parked FX layer onto the finished frame. Called once from {@link
     * com.lowdragmc.photon.client.postfx.PhotonPostFX#onLevelRenderComplete()} — after
     * {@code LevelRenderer.renderLevel} has returned, and before the custom effect chain so effects
     * see the FX.
     *
     * <p>That seam is what buys {@link FXCompositeMode#LATE} its two fixes at once: it sits after the
     * clouds and weather in Fast/Fancy, and after {@code transparencyChain.process()} in Fabulous —
     * where the five layer targets have already been resolved into the main one. Photon never
     * participated in that chain (its FX went into the main/opaque target and were then painted over
     * by water, clouds and weather alike), so Fabulous is fixed by the same code path rather than by
     * a mode of its own.
     *
     * @param onto a copy of the frame with more than 8 bits, for what follows to see how bright the effects are; null for
     *             the frame itself
     */
    public static void compositePendingLateLayer(@Nullable RenderTarget onto) {
        var layer = pendingLateLayer;
        if (layer == null) return;
        pendingLateLayer = null;
        // the level may be rendered again this frame, and starts a layer of its own
        lateLayerStarted = false;
        var frame = UISurface.currentTarget();
        drawOverFrame(layer, onto == null ? frame : onto, frame.getDepthTextureId(), pendingLateBloom);
    }

    /** Lays a layer of effects, and whatever they distort, over the finished frame. */
    static void drawOverFrame(RenderTarget layer, RenderTarget frame, int depthTexture, boolean bloom) {
        // Nothing else will ever see these pixels, so no other bloom can reach them — ours is the
        // only one they can get. It runs here, once, on the layer both queues finished accumulating.
        if (bloom) PhotonPostProcessing.prepareTarget(layer.width, layer.height);
        int colorTexture = bloomedColorOf(layer, bloom);
        // bindWrite(true) also restores the full-frame viewport that the bloom chain left mip-sized
        frame.bindWrite(true);
        SceneBlit.compositePremultipliedToBound(colorTexture, layer.getColorTextureId(), false);
        // after the composite, so the stacked distortions bend the layer together with the frame
        StackedDistortion.bend(frame, depthTexture);
    }

    /** Whether effects are all that is still to come over a shader pack's finished frame. */
    public static boolean isPackLayerPending() {
        return PackLayer.isAloneOverFrame();
    }

    /** @param copy as for {@link #compositePendingLateLayer} */
    public static void redirectPackLayer(@Nullable RenderTarget copy) {
        PackLayer.redirect(copy);
    }

    /** After a level was rendered, once every layer of it is in the frame. */
    public static void endLevel() {
        PackLayer.endLevel();
    }

    /** At {@code AFTER_TRIPWIRE_BLOCKS}, where a shader pack has drawn the opaque parts of the first-person hands. */
    public static void afterHands() {
        PackLayer.hideBehindHands();
    }

    /** Frees the layer for shader packs; the next effects drawn under one make it again. */
    public static void releasePackLayer() {
        PackLayer.release();
    }

    /**
     * Whether no further Photon build follows this one this frame. The opaque queue always renders
     * before the translucent one (vanilla splits its particle pass in two, and the editor scene calls
     * its manager once per filter), so the translucent build is always last — and an opaque build is
     * only last when nothing is queued behind it.
     */
    private boolean isLastBuildThisFrame() {
        return this == ParticleQueueRenderType.TRANSLUCENT_QUEUE.pipeline
                || !ParticleQueueRenderType.TRANSLUCENT_QUEUE.hasQueuedParticles();
    }

    private void clearRenderingState() {
        buckets.clear();
        nextSubmissionOrder = 0;
        sortedAll = List.of();
        activeGroup = List.of();
        lateGroup = null;
        lateLayer = false;
        packLayer = false;
        maskSubPass = false;
        wireframeSubPass = false;
        camera = null;
    }

    public void setupRenderingState(Camera camera, float partialTicks) {
        this.camera = camera;
        this.partialTicks = partialTicks;
        var position = camera.getPosition();
        sortOriginX = sortOrigin(position.x, position.z);
        sortOriginZ = sortOrigin(position.z, position.x);
    }

    // Within the range float distances are fine, and buckets sort as they always did. Beyond it they are measured from a
    // grid point near the camera, which keeps them exact, also for an effect held at the world origin.
    static double sortOrigin(double coordinate, double other) {
        return Math.abs(coordinate) < SORT_RANGE && Math.abs(other) < SORT_RANGE ? 0 : FXObject.originFor(coordinate);
    }

    private static final double SORT_RANGE = 65536;

    private Vector3f sortEye() {
        var position = camera.getPosition();
        return new Vector3f((float) (position.x - sortOriginX), (float) position.y, (float) (position.z - sortOriginZ));
    }

    public void pipeQueue(@Nonnull PhotonFXRenderPass renderPass, @Nonnull Collection<IParticle> queue) {
        pipeQueue(renderPass, queue, null);
    }

    public void pipeQueue(@Nonnull PhotonFXRenderPass renderPass, @Nonnull Collection<IParticle> queue,
                          @Nullable Emitter owner) {
        var groups = SortingGroupObject.ancestorsOf(owner);
        // a distance-sorted emitter gets its own bucket, placed by its own position
        boolean perEmitterSort = owner != null && renderPass.isSortByDistance();
        var key = new DrawKey(renderPass, groups, perEmitterSort ? owner : null);
        var bucket = buckets.computeIfAbsent(key, k -> new DrawBucket(
                k, new ArrayDeque<>(queue.size()), nextSubmissionOrder++,
                owner != null ? sortPosition(owner, sortOriginX, sortOriginZ) : null));
        bucket.particles.addAll(queue);
    }

    ///  Scene Sampler

    /** What a scene-sampling material (soft particles, refraction, distortion) reads. */
    public record SceneSamplers(int colorTexture, int depthTexture) {}

    /**
     * Scene colour and depth for the materials drawing in this build.
     *
     * <p>Under a shader pack these are the pack's own textures, bound directly: {@code DRAW_TARGET}
     * is a transparent accumulator there, so copying it would hand every sampling material a black
     * frame. No feedback loop is possible — neither texture is a draw target while Photon renders
     * (we are bound to {@code DRAW_TARGET}), and the composite happens after the last sample. In a
     * {@link PackLayer} what reads the colour is held until the scene is there as it is shown, and
     * the depth of a pack that renders smaller than the screen is read from the layer, enlarged.
     *
     * <p>The pack's scene colour is <b>lit, pre-tonemap, and in the pack's working colour space</b>
     * (linear Rec.2020 for Photon/SixthSurge), and it does not contain FX drawn earlier in the same
     * frame. Materials authored against the plain path will read differently; that is reported as a
     * degradation rather than silently papered over.
     */
    public @Nonnull SceneSamplers getSceneSamplers() {
        var samplers = sceneSamplers();
        return portalContent ? new SceneSamplers(samplers.colorTexture(), PortalStencil.interiorDepth()) : samplers;
    }

    /**
     * The same for what covers all behind it: with the effects drawn so far, also where those are in a layer of their
     * own. Changes the render state, so it has to happen before a pass sets up its own.
     */
    public SceneSamplers getSceneSoFar() {
        if (!lateLayer || !lateLayerDrawn || portalContent) return getSceneSamplers();
        var viewport = PositionedRect.of(GlStateManager.Viewport.x(), GlStateManager.Viewport.y(), GlStateManager.Viewport.width(), GlStateManager.Viewport.height());
        var sampler = getLateSceneSampler();
        sampler.bindWrite(true);
        SceneBlit.compositePremultipliedToBound(DRAW_TARGET.getColorTextureId(), DRAW_TARGET.getColorTextureId(), false);
        // the others get the frame alone
        IS_SCENE_SAMPLER_DIRTY = true;
        bindDrawing();
        RenderSystem.viewport(viewport.position.x, viewport.position.y, viewport.size.width, viewport.size.height);
        return new SceneSamplers(sampler.getColorTextureId(), sampler.getDepthTextureId());
    }

    /** The depth that what is drawn now is tested against. Not to be read while drawing into that. */
    public static int drawDepth() {
        return depthOf(DRAW_TARGET);
    }

    /** The scene before anything of this build is drawn. */
    private VFXScene sceneSoFar() {
        if (irisTarget != null) {
            return new VFXScene(irisTarget.sceneColorTexture(), irisTarget.sceneDepthTexture(), VFXScene.ALL,
                    packLayer ? PackLayer.plannedDepthScale() : 1);
        }
        var target = UISurface.currentTarget();
        float width = target.width, height = target.height;
        var part = new Vector4f(GlStateManager.Viewport.x() / width, GlStateManager.Viewport.y() / height,
                GlStateManager.Viewport.width() / width, GlStateManager.Viewport.height() / height);
        return new VFXScene(target.getColorTextureId(), target.getDepthTextureId(), part, 1);
    }

    private SceneSamplers sceneSamplers() {
        if (heldScene != 0) {
            int depth = layerDepth();
            // stale only for what did not say that it reads this
            return new SceneSamplers(heldSceneStale ? heldScene : SCENE_SAMPLER.getColorTextureId(), depth);
        }
        if (irisTarget != null) {
            if (!packLayer) {
                IrisCompat.degrade("SCENE_SAMPLER", "materials sampling scene colour read the pack's "
                        + "colortex0 (lit, pre-tonemap, pack colour space) instead of the finished frame");
            }
            int depth = packLayer && !PackLayer.depthLinesUp() ? layerDepth() : irisTarget.sceneDepthTexture();
            return new SceneSamplers(irisTarget.sceneColorTexture(), depth);
        }
        if (lateLayer) {
            // DRAW_TARGET is a transparent accumulator here, so the usual "copy what we are drawing
            // onto" would hand every sampling material a black frame. Sample the real frame instead.
            //
            // The depth handed out is the LIVE one (water included), NOT the opaque snapshot the
            // layer depth-tests against — deliberately. Hardware rejection against the snapshot is
            // what stops a water surface slicing the effect in half; a DepthFade against the live
            // depth is what makes the part that does reach the water fade out softly instead of
            // ending on a hard line.
            var sampler = getLateSceneSampler();
            return new SceneSamplers(sampler.getColorTextureId(), sampler.getDepthTextureId());
        }
        var sampler = getSceneSampler();
        return new SceneSamplers(sampler.getColorTextureId(), sampler.getDepthTextureId());
    }

    /** The frame as it stands at the particle pass — colour and live depth straight off MC's main
     *  target, since the late layer itself holds neither. */
    private HDRTarget getLateSceneSampler() {
        if (SCENE_SAMPLER != null && !IS_SCENE_SAMPLER_DIRTY) return SCENE_SAMPLER;
        var mainTarget = UISurface.currentTarget();
        SCENE_SAMPLER = resize(SCENE_SAMPLER, DRAW_TARGET.width, DRAW_TARGET.height, true);
        SCENE_SAMPLER.copyDepthAndColorFrom(mainTarget);
        IS_SCENE_SAMPLER_DIRTY = false;
        sceneSamplerCopies++;
        bindDrawing();
        return SCENE_SAMPLER;
    }

    /** The depth the pack layer is tested against, in a texture that can be read while it is. */
    private int layerDepth() {
        if (SCENE_SAMPLER == null || IS_SCENE_SAMPLER_DIRTY) {
            SCENE_SAMPLER = resize(SCENE_SAMPLER, DRAW_TARGET.width, DRAW_TARGET.height, true);
            SCENE_SAMPLER.copyDepthFrom(DRAW_TARGET);
            IS_SCENE_SAMPLER_DIRTY = false;
            sceneSamplerCopies++;
            bindDrawing();
        }
        return SCENE_SAMPLER.getDepthTextureId();
    }

    /**
     * What a held build reads: the scene with everything of the layer drawn so far. Changes the render state, so it
     * has to happen before a material sets up its own.
     */
    private void updateHeldScene() {
        int viewportX = GlStateManager.Viewport.x();
        int viewportY = GlStateManager.Viewport.y();
        int viewportWidth = GlStateManager.Viewport.width();
        int viewportHeight = GlStateManager.Viewport.height();
        SCENE_SAMPLER = resize(SCENE_SAMPLER, DRAW_TARGET.width, DRAW_TARGET.height, true);
        SCENE_SAMPLER.copyDepthFrom(DRAW_TARGET);
        SCENE_SAMPLER.bindWrite(true);
        GlStateManager._colorMask(true, true, true, true);
        GlStateManager._clearColor(0f, 0f, 0f, 1f);
        GlStateManager._clear(GL11.GL_COLOR_BUFFER_BIT, Minecraft.ON_OSX);
        SceneBlit.writeBackToBound(heldScene);
        SceneBlit.compositePremultipliedToBound(DRAW_TARGET.getColorTextureId(), DRAW_TARGET.getColorTextureId(), false);
        IS_SCENE_SAMPLER_DIRTY = false;
        heldSceneStale = false;
        sceneSamplerCopies++;
        bindDrawing();
        RenderSystem.viewport(viewportX, viewportY, viewportWidth, viewportHeight);
    }

    public @Nonnull HDRTarget getSceneSampler() {
        if (SCENE_SAMPLER != null && !IS_SCENE_SAMPLER_DIRTY) return SCENE_SAMPLER;
        updateSceneSampler();
        bindDrawing();
        return SCENE_SAMPLER;
    }

    public void markSceneSamplerDirty() {
        // On the pack path there is nothing to refresh: samplers point straight at Iris' textures,
        // so this also skips a full-screen copy per drawing pass.
        if (irisTarget != null && heldScene == 0) return;
        heldSceneStale = true;
        // Nor on the late path: what it samples is MC's main target, which no draw of ours touches
        // until the composite. Re-copying it per pass would be a full-screen blit for an image that
        // cannot have changed. The one copy a build does need is forced in renderGroup().
        if (lateLayer) {
            lateLayerDrawn = true;
            return;
        }
        IS_SCENE_SAMPLER_DIRTY = true;
    }

    private void updateSceneSampler() {
        SCENE_SAMPLER = resize(SCENE_SAMPLER, DRAW_TARGET.width, DRAW_TARGET.height, true);
        SCENE_SAMPLER.copyDepthAndColorFrom(DRAW_TARGET);
        IS_SCENE_SAMPLER_DIRTY = false;
        sceneSamplerCopies++;
    }

    /** See {@link #sceneSamplerCopies}. */
    public static int sceneSamplerCopies() {
        return sceneSamplerCopies;
    }
}