package com.lowdragmc.photon.client.compat.iris.internal;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableSet;
import com.google.common.collect.Lists;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.compat.iris.CompositeCutContext;
import com.lowdragmc.photon.client.compat.iris.CompositeCutListener;
import com.lowdragmc.photon.client.compat.iris.PackChain;
import com.lowdragmc.photon.client.compat.iris.PackScene;
import com.lowdragmc.photon.client.compat.iris.SceneCutFinder;
import com.lowdragmc.photon.core.mixins.iris.CompositePassAccessor;
import com.lowdragmc.photon.core.mixins.iris.CompositeRendererAccessor;
import com.lowdragmc.photon.core.mixins.iris.IrisRenderingPipelineAccessor;
import com.mojang.blaze3d.platform.GlStateManager;
import net.irisshaders.iris.Iris;
import net.irisshaders.iris.pipeline.FinalPassRenderer;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.targets.DepthTexture;
import net.irisshaders.iris.targets.RenderTargets;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL30;

import java.lang.ref.WeakReference;
import java.util.List;

/**
 * What is known about the active pipeline's composite passes, and the {@link PackScreen} drawing into them. Pass lists,
 * flip snapshots and texture names are fixed per {@code IrisRenderingPipeline} (one per pack, option set and dimension).
 * Render thread only.
 */
final class CompositeCutRegistry implements CompositeCutListener {

    // weak: a dead pipeline is a lot of memory, and nothing tells the registry when shaders go off
    private WeakReference<IrisRenderingPipeline> pipeline = new WeakReference<>(null);
    // both once per pipeline: they read every program and its source
    private @Nullable PackChain chain;
    private @Nullable SceneCutFinder.Result sceneCut;
    // holds on to much of its pipeline, so onFrameEnd() looks after it
    private @Nullable PackScreen screen;

    void invalidate() {
        pipeline = new WeakReference<>(null);
        chain = null;
        sceneCut = null;
        if (screen == null) return;
        // whoever asks may be in the middle of drawing, and deleting framebuffers binds the default one
        int bound = GlStateManager.getBoundFramebuffer();
        screen.close();
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, bound);
        screen = null;
    }

    void abandon(String reason) {
        if (screen == null) return;
        int bound = GlStateManager.getBoundFramebuffer();
        screen.refuse(reason);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, bound);
    }

    void shown(List<PackScene.Layer> layers, int texture) {
        if (screen != null && isCurrent()) screen.shown(layers, texture);
    }

    void onFrameEnd() {
        if (screen != null && !isCurrent()) invalidate();
    }

    private boolean isCurrent() {
        var current = Iris.getPipelineManager().getPipelineNullable();
        return current != null && current == pipeline.get();
    }

    /** The one place that draws into the pack, for the pipeline in use; null without one. */
    @Nullable PackScreen screen() {
        var current = current();
        if (current == null) return null;
        if (screen == null) screen = new PackScreen(current, chain, sceneCut());
        return screen;
    }

    /** Whether something can be drawn into the pipeline in use, or that is not known yet. */
    boolean mayTakeIn() {
        var screen = screen();
        return screen != null && !screen.isRefused();
    }

    @Nullable String status() {
        if (!(Iris.getPipelineManager().getPipelineNullable() instanceof IrisRenderingPipeline)) return null;
        return screen == null ? "nothing has asked for it" : screen.toString();
    }

    @Override
    public boolean wants(String passName) {
        // another pipeline's passes may have the same names
        return screen != null && isCurrent() && screen.wants(passName);
    }

    @Override
    public void beforePass(String passName, CompositeCutContext context) {
        if (screen != null) screen.beforePass(passName);
    }

    /** The pipeline in use, with what is known about it up to date; null without one of Iris' own. */
    private @Nullable IrisRenderingPipeline current() {
        if (!(Iris.getPipelineManager().getPipelineNullable() instanceof IrisRenderingPipeline current)) {
            invalidate();
            return null;
        }
        if (current != pipeline.get()) {
            invalidate();
            pipeline = new WeakReference<>(current);
            long began = System.nanoTime();
            try {
                chain = PackChainReader.read(current);
                sceneCut = chain == null ? null : SceneCutFinder.find(chain);
                Photon.LOGGER.debug("Read the composite chain of {} in {} ms", Iris.getCurrentPackName(), (System.nanoTime() - began) / 1_000_000);
            } catch (Throwable t) {
                // an Iris version that keeps things elsewhere, or a source nobody foresaw: the pack is just not understood
                Photon.LOGGER.warn("Could not read the composite chain of {}", Iris.getCurrentPackName(), t);
            }
        }
        return current;
    }

    /** Null without a shader pipeline, or when its chain could not be read. */
    @Nullable SceneCutFinder.Result sceneCut() {
        return current() == null ? null : sceneCut;
    }

    static @Nullable ImmutableSet<Integer> readsFromAltAt(ImmutableList<?> passes, int index,
                                                         @Nullable ImmutableSet<Integer> finalReads) {
        return PackChain.readsFromAltAt(Lists.transform(passes, CompositeCutRegistry::declaredReads), index, finalReads);
    }

    /** The same by the pass's name, for a pipeline whose chain could be read. */
    static ImmutableSet<Integer> readsFromAltAt(IrisRenderingPipeline pipeline, String passName) {
        var accessor = (IrisRenderingPipelineAccessor) pipeline;
        var passes = ((CompositeRendererAccessor) accessor.photon$compositeRenderer()).photon$passes();
        var finalReads = finalReadsFromAlt(accessor.photon$finalPassRenderer());
        int index = 0;
        while (index < passes.size() && !((CompositePassAccessor) passes.get(index)).photon$name().equals(passName)) index++;
        var reads = readsFromAltAt(passes, index, finalReads);
        if (reads == null) throw new UnsupportedOperationException("the textures " + passName + " reads are not known");
        return reads;
    }

    static int half(RenderTargets targets, int colortex, boolean alt) {
        var target = targets.get(colortex);
        return alt ? target.getAltTexture() : target.getMainTexture();
    }

    static @Nullable ImmutableSet<Integer> finalReadsFromAlt(@Nullable FinalPassRenderer renderer) {
        return renderer instanceof FinalPassParts parts ? parts.photon$readsFromAlt() : null;
    }

    static int depthTexture(@Nullable RenderTargets renderTargets, int index) {
        if (renderTargets == null) return 0;
        return switch (index) {
            case 0 -> renderTargets.getDepthTexture();
            case 1 -> textureOf(renderTargets.getDepthTextureNoTranslucents());
            case 2 -> textureOf(renderTargets.getDepthTextureNoHand());
            default -> 0;
        };
    }

    private static int textureOf(@Nullable DepthTexture texture) {
        return texture == null ? 0 : texture.getTextureId();
    }

    private static @Nullable ImmutableSet<Integer> declaredReads(Object pass) {
        return ((CompositePassAccessor) pass).photon$stageReadsFromAlt();
    }
}
