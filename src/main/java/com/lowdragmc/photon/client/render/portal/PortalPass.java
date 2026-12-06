package com.lowdragmc.photon.client.render.portal;

import com.lowdragmc.photon.client.gameobject.emitter.data.PortalRole;
import com.lowdragmc.photon.client.render.PhotonSceneCapture;
import com.lowdragmc.photon.client.render.PhotonStage;
import com.lowdragmc.photon.client.render.PhotonWorldRenderState.DrawJob;
import com.lowdragmc.photon.client.render.pass.PassForm;
import com.lowdragmc.photon.client.render.pass.PassState;
import com.lowdragmc.photon.client.render.pass.StencilReference;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Stencil portals ({@code RendererSetting}'s portal) as a phase of the pass that draws them. The masks of a group and
 * cutoff draw their coverage, which opens the group's portal in {@link PortalStencil}; then the contents that show
 * around the portals; then, with the depth inside them sunk to the far plane, the contents that show through them —
 * each in draw order. A draw takes part as the pass's own form of its pipeline with the portal's over it
 * ({@link PassState}), so a portal drawn into the deferred layer accumulates there like everything else in it.
 * <p>
 * A group's masks and contents meet in one stencil, so they must be drawn by one pass: {@link #route} settles that
 * once a view's draws are baked.
 */
public final class PortalPass {

    /** Draws one of the pass's draws as the pass draws it: in {@code state}, into {@code color} over {@code depth}. */
    @FunctionalInterface
    public interface Drawer {
        /**
         * @param interiorDepth for a portal's content, what its scene-depth samplers read in place of the scene's
         *                      depth, so what shows through one fades against what lies behind it, not against the
         *                      wall it opens; copied on first ask. Null for a mask's coverage.
         */
        void draw(int index, PassState state, GpuTextureView color, GpuTextureView depth,
                  @Nullable Supplier<GpuTextureView> interiorDepth);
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
     * draws, before any stage drains.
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
     * The portal phase of a pass drawing {@code jobs} (sorted) in {@code pass} into {@code color}, tested against
     * {@code depth}. {@code sceneDepth} is the pass's capture of that depth, when it took one.
     */
    public static void run(List<? extends DrawJob> jobs, PassState pass, GpuTextureView color,
                           @Nullable GpuTextureView depth, @Nullable GpuTextureView sceneDepth, Drawer drawer) {
        // a portal phase seeds its depth-stencil from the pass's depth
        if (depth == null || !hasPortal(jobs)) return;
        // the seed is sampled, which the editor's scene depth cannot be: its capture can
        var seed = (depth.texture().usage() & GpuTexture.USAGE_TEXTURE_BINDING) != 0 ? depth
                : sceneDepth != null ? sceneDepth : PhotonSceneCapture.captureDepth(depth);
        if (!PortalStencil.begin(color, seed)) return;
        if (phaseObserver != null) phaseObserver.accept(pass);

        // masks batch by group and cutoff, in draw order; a group's batches open the same stencil id
        var batches = new ArrayList<List<Integer>>();
        for (int i = 0; i < jobs.size(); i++) {
            var portal = jobs.get(i).portal();
            if (portal == null || !portal.role().isMask()) continue;
            List<Integer> batch = null;
            for (var candidate : batches) {
                var first = Objects.requireNonNull(jobs.get(candidate.getFirst()).portal());
                if (first.group().equals(portal.group()) && first.cutoff() == portal.cutoff()) {
                    batch = candidate;
                    break;
                }
            }
            if (batch == null) batches.add(batch = new ArrayList<>());
            batch.add(i);
        }
        var ids = new HashMap<String, Integer>();
        for (var batch : batches) {
            var first = Objects.requireNonNull(jobs.get(batch.getFirst()).portal());
            var id = ids.get(first.group());
            if (id == null) {
                if (ids.size() >= PortalStencil.MAX_GROUPS) continue;
                ids.put(first.group(), id = ids.size() + 1);
            }
            var coverage = PortalStencil.beginCoverage();
            for (int i : batch) {
                draw(drawer, i, PassState.COVERAGE, coverage, false, 0);
            }
            PortalStencil.open(color, id, first.cutoff());
        }

        var inside = false;
        for (int i = 0; i < jobs.size(); i++) {
            var portal = jobs.get(i).portal();
            if (portal == null) continue;
            if (portal.role() == PortalRole.INSIDE) {
                inside |= ids.containsKey(portal.group());
            } else if (portal.role() == PortalRole.OUTSIDE) {
                var id = ids.get(portal.group());
                // no portal of its group opened: all of it is outside
                draw(drawer, i, id == null ? pass : pass.in(PassForm.PORTAL_OUTSIDE), color, true, id == null ? 0 : id);
            }
        }
        if (!inside) return;
        PortalStencil.sink(color);
        for (int i = 0; i < jobs.size(); i++) {
            var portal = jobs.get(i).portal();
            if (portal == null || portal.role() != PortalRole.INSIDE) continue;
            var id = ids.get(portal.group());
            if (id != null) {
                draw(drawer, i, pass.in(PassForm.PORTAL_INSIDE), color, true, id);
            }
        }
    }

    private static void draw(Drawer drawer, int index, PassState state, GpuTextureView color, boolean content, int id) {
        try (var ignored = StencilReference.set(id)) {
            drawer.draw(index, state, color, PortalStencil.depth(), content ? PortalStencil::interior : null);
        }
        PortalStencil.markDirty();
    }
}
