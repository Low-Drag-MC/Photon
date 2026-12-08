package com.lowdragmc.photon.client.render.portal;

import com.lowdragmc.photon.client.gameobject.emitter.data.PortalRole;
import com.lowdragmc.photon.client.render.PhotonSceneCapture;
import com.lowdragmc.photon.client.render.PhotonStage;
import com.lowdragmc.photon.client.render.PhotonWorldRenderState.DrawJob;
import com.lowdragmc.photon.client.render.pass.PassForm;
import com.lowdragmc.photon.client.render.pass.PassState;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.ScissorState;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.function.Consumer;

/**
 * Stencil portals ({@code RendererSetting}'s portal) as a phase of the pass that draws them. The masks of a group and
 * cutoff draw their coverage, which opens the group's portal in {@link PortalStencil}; then the contents that show
 * around the portals; then, with the depth inside them sunk to the far plane, the contents that show through them —
 * each in draw order. A draw takes part as the pass's own form of its pipeline with the portal's over it
 * ({@link PassState}), so a portal drawn into the deferred layer accumulates there like everything else in it.
 * <p>
 * As every draw of a frame, the phase is settled before any pass opens ({@link #plan}): which group opens which id,
 * the pipeline each draw takes, the cutoffs' blocks. Running it ({@link #run}) only records.
 * <p>
 * A group's masks and contents meet in one stencil, so they must be drawn by one pass: {@link #route} settles that
 * once a view's draws are baked.
 */
public final class PortalPass {

    /** What the phase needs of a resolved draw. */
    public interface Draw<D extends Draw<D>> {
        /** Its part in a portal, null for a plain draw. */
        @Nullable
        PortalPart portal();

        /** The pipeline as its material authored it. */
        RenderPipeline pipeline();

        D withPipeline(RenderPipeline pipeline);

        /** Whether it samples the scene's depth, which inside a portal is the portal's own. */
        boolean readsSceneDepth();
    }

    /** Records draws of the phase into {@code color} over {@code depth}. */
    @FunctionalInterface
    public interface Recorder<D> {
        /**
         * @param interiorDepth what the draws' scene-depth samplers read in place of the scene's depth, so what shows
         *                      through a portal fades against what lies behind it, not against the wall it opens. Null
         *                      for a mask's coverage, or when none of them reads it.
         */
        void record(List<D> draws, GpuTextureView color, GpuTextureView depth,
                    @Nullable GpuTextureView interiorDepth);
    }

    /** A group's masks of one cutoff, opening portal {@code id}. */
    public record Opening<D>(int id, GpuBufferSlice params, List<D> masks) {
    }

    /** A pass's portal phase, planned. */
    public static final class Phase<D> {
        final PassState pass;
        final List<Opening<D>> openings = new ArrayList<>();
        final List<D> outside = new ArrayList<>();
        final List<D> inside = new ArrayList<>();

        private Phase(PassState pass) {
            this.pass = pass;
        }

        public boolean isEmpty() {
            return openings.isEmpty() && outside.isEmpty() && inside.isEmpty();
        }
    }

    /**
     * Dev hook for the uitests: the pass every portal phase runs in, as it begins — which shows where the view routed
     * a group, and that its draws went there. Null in play.
     */
    @Nullable
    public static Consumer<PassState> phaseObserver;

    private PortalPass() {
    }

    /**
     * Keep every portal group in one pass: a group goes to the deferred layer only when each of its draws does — one
     * that cannot (a blend a transparent layer cannot reproduce) keeps the whole group where it draws. Groups are
     * independent stencils, so one held in place does not hold the others. {@code baked} is a view's whole frame of
     * draws, before any stage resolves.
     */
    public static void route(List<DrawJob> baked) {
        HashMap<String, PhotonStage> inPlace = null;
        for (var job : baked) {
            var portal = job.portal();
            if (portal != null && job.stage() != PhotonStage.DEFERRED) {
                if (inPlace == null) inPlace = new HashMap<>();
                inPlace.putIfAbsent(portal.group(), job.stage());
            }
        }
        if (inPlace == null) return;
        var held = inPlace;
        baked.replaceAll(job -> {
            var portal = job.portal();
            var stage = portal == null || job.stage() != PhotonStage.DEFERRED ? null : held.get(portal.group());
            return stage == null ? job : job.withStage(stage);
        });
    }

    public static boolean hasPortal(List<? extends DrawJob> jobs) {
        for (var job : jobs) {
            if (job.portal() != null) return true;
        }
        return false;
    }

    /**
     * The portal phase of a pass drawing {@code draws} (sorted, as their materials authored them) in {@code pass}.
     * Null when none of them is a portal's. Before any pass opens: the cutoffs upload.
     */
    @Nullable
    public static <D extends Draw<D>> Phase<D> plan(List<D> draws, PassState pass) {
        Phase<D> phase = null;
        // masks batch by group and cutoff, in draw order; a group's batches open the same stencil id
        var batches = new ArrayList<List<D>>();
        for (var draw : draws) {
            var portal = draw.portal();
            if (portal == null) continue;
            if (phase == null) phase = new Phase<>(pass);
            if (!portal.role().isMask()) continue;
            List<D> batch = null;
            for (var candidate : batches) {
                var first = candidate.getFirst().portal();
                if (first.group().equals(portal.group()) && first.cutoff() == portal.cutoff()) {
                    batch = candidate;
                    break;
                }
            }
            if (batch == null) batches.add(batch = new ArrayList<>());
            batch.add(draw);
        }
        if (phase == null) return null;
        var ids = new HashMap<String, Integer>();
        for (var batch : batches) {
            var first = batch.getFirst().portal();
            var id = ids.get(first.group());
            if (id == null) {
                if (ids.size() >= PortalStencil.MAX_GROUPS) continue;
                ids.put(first.group(), id = ids.size() + 1);
            }
            var masks = new ArrayList<D>(batch.size());
            for (var mask : batch) {
                masks.add(mask.withPipeline(PassState.COVERAGE.pipeline(mask.pipeline())));
            }
            phase.openings.add(new Opening<>(id, PortalStencil.params(first.cutoff()), masks));
        }
        for (var draw : draws) {
            var portal = draw.portal();
            if (portal == null) continue;
            var id = ids.get(portal.group());
            if (portal.role() == PortalRole.OUTSIDE) {
                // no portal of its group opened: all of it is outside, still over the portal's depth-stencil
                var state = id == null ? pass.in(PassForm.PORTAL_UNCLIPPED, 0) : pass.in(PassForm.PORTAL_OUTSIDE, id);
                phase.outside.add(draw.withPipeline(state.pipeline(draw.pipeline())));
            } else if (portal.role() == PortalRole.INSIDE && id != null) {
                phase.inside.add(draw.withPipeline(pass.in(PassForm.PORTAL_INSIDE, id).pipeline(draw.pipeline())));
            }
        }
        return phase;
    }

    /**
     * Run {@code phase} into {@code color}, tested against {@code depth}. {@code sceneDepth} is the pass's capture of
     * that depth, when it took one. Between passes: each step and batch opens its own.
     */
    public static <D extends Draw<D>> void run(Phase<D> phase, GpuTextureView color, @Nullable GpuTextureView depth,
                                               @Nullable GpuTextureView sceneDepth, @Nullable ScissorState scissor,
                                               Recorder<D> recorder) {
        if (depth == null || phase.isEmpty()) return;
        // the seed is sampled, which not every pass's depth can be: its capture can
        var seed = (depth.texture().usage() & GpuTexture.USAGE_TEXTURE_BINDING) != 0 ? depth
                : sceneDepth != null ? sceneDepth : PhotonSceneCapture.captureDepth(depth);
        if (seed == null || !PortalStencil.begin(color, seed)) return;
        if (phaseObserver != null) phaseObserver.accept(phase.pass);

        for (var opening : phase.openings) {
            var coverage = PortalStencil.beginCoverage();
            recorder.record(opening.masks(), coverage, PortalStencil.depth(), null);
            PortalStencil.markDirty();
            PortalStencil.open(color, opening.id(), opening.params(), scissor);
        }
        if (!phase.outside.isEmpty()) {
            recordContent(phase.outside, color, recorder);
        }
        if (!phase.inside.isEmpty()) {
            PortalStencil.sink(color, scissor);
            recordContent(phase.inside, color, recorder);
        }
    }

    /**
     * Content in draw order. A draw reading the interior sees the depth every earlier draw wrote, so one after a
     * depth-writing draw starts a new run over a fresh copy.
     */
    private static <D extends Draw<D>> void recordContent(List<D> draws, GpuTextureView color, Recorder<D> recorder) {
        int start = 0;
        var reads = false;
        var wrote = false;
        for (int i = 0; i < draws.size(); i++) {
            var draw = draws.get(i);
            if (wrote && draw.readsSceneDepth()) {
                recordRun(draws.subList(start, i), reads, color, recorder);
                start = i;
                reads = wrote = false;
            }
            reads |= draw.readsSceneDepth();
            var depthState = draw.pipeline().getDepthStencilState();
            wrote |= depthState != null && depthState.writeDepth();
        }
        recordRun(draws.subList(start, draws.size()), reads, color, recorder);
    }

    private static <D> void recordRun(List<D> draws, boolean readsDepth, GpuTextureView color, Recorder<D> recorder) {
        recorder.record(draws, color, PortalStencil.depth(), readsDepth ? PortalStencil.interior() : null);
        PortalStencil.markDirty();
    }
}
