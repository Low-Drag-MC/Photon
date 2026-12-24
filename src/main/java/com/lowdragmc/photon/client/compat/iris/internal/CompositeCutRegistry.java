package com.lowdragmc.photon.client.compat.iris.internal;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableSet;
import com.google.common.collect.Lists;
import com.lowdragmc.photon.client.compat.iris.CompositeCutLayout;
import com.lowdragmc.photon.client.compat.iris.CompositeCuts;
import com.lowdragmc.photon.core.mixins.iris.CompositePassAccessor;
import com.lowdragmc.photon.core.mixins.iris.CompositeRendererAccessor;
import com.lowdragmc.photon.core.mixins.iris.IrisRenderingPipelineAccessor;
import com.mojang.blaze3d.platform.GlStateManager;
import net.irisshaders.iris.Iris;
import net.irisshaders.iris.gl.program.ComputeProgram;
import net.irisshaders.iris.pipeline.FinalPassRenderer;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.shaderpack.properties.PackRenderTargetDirectives;
import net.irisshaders.iris.targets.DepthTexture;
import net.irisshaders.iris.targets.RenderTargets;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The active pipeline's composite passes and their buffers. Pass lists, flip snapshots and texture
 * names are fixed per {@code IrisRenderingPipeline} (one per pack, option set and dimension); sizes are
 * read live because a window resize keeps the texture names. Render thread only.
 */
final class CompositeCutRegistry {

    // weak: nothing tells the registry when shaders go off, and a dead pipeline is a lot of memory
    private WeakReference<IrisRenderingPipeline> pipeline = new WeakReference<>(null);
    // index = pass list index; glGetUniformLocation per program and name, so once per pipeline
    private @Nullable List<Set<Integer>> samples;

    void invalidate() {
        pipeline = new WeakReference<>(null);
        samples = null;
    }

    @Nullable CompositeCutLayout layout(String packName) {
        if (!(Iris.getPipelineManager().getPipelineNullable() instanceof IrisRenderingPipeline current)) {
            invalidate();
            return null;
        }
        if (current != pipeline.get()) {
            invalidate();
            pipeline = new WeakReference<>(current);
        }
        var accessor = (IrisRenderingPipelineAccessor) current;
        var renderTargets = accessor.photon$renderTargets();
        var passes = ((CompositeRendererAccessor) accessor.photon$compositeRenderer()).photon$passes();
        var finalReads = finalReadsFromAlt(accessor.photon$finalPassRenderer());
        if (samples == null) {
            samples = collectSamples(passes, renderTargets.getRenderTargetCount());
        }

        List<CompositeCutLayout.Target> targets = new ArrayList<>();
        for (int k = 0; k < renderTargets.getRenderTargetCount(); k++) {
            var target = renderTargets.get(k);
            if (target == null) {
                targets.add(new CompositeCutLayout.Target(k, 0, 0, 0, 0, 0, false));
            } else {
                var format = target.getInternalFormat();
                targets.add(new CompositeCutLayout.Target(k, target.getMainTexture(), target.getAltTexture(),
                        format.getGlFormat(), target.getWidth(), target.getHeight(),
                        format.getPixelFormat().isInteger()));
            }
        }

        List<CompositeCutLayout.Pass> passList = new ArrayList<>();
        for (int i = 0; i < passes.size(); i++) {
            var pass = (CompositePassAccessor) passes.get(i);
            passList.add(new CompositeCutLayout.Pass(pass.photon$name(), i, pass.photon$program() == null,
                    readsFromAltAt(passes, i, finalReads), samples.get(i)));
        }
        passList.add(new CompositeCutLayout.Pass(CompositeCuts.FINAL, -1, false, finalReads, null));

        return new CompositeCutLayout(packName, renderTargets.getCurrentWidth(), renderTargets.getCurrentHeight(),
                targets, depthTexture(renderTargets, 0), depthTexture(renderTargets, 1),
                depthTexture(renderTargets, 2), passList, CompositeCuts.firedLastFrame(),
                CompositeCuts.passesLastFrame());
    }

    static @Nullable ImmutableSet<Integer> readsFromAltAt(ImmutableList<?> passes, int index,
                                                         @Nullable ImmutableSet<Integer> finalReads) {
        return CompositeCutLayout.readsFromAltAt(Lists.transform(passes, CompositeCutRegistry::declaredReads),
                index, finalReads);
    }

    static @Nullable ImmutableSet<Integer> finalReadsFromAlt(@Nullable FinalPassRenderer renderer) {
        return renderer instanceof FinalPassReadSet readSet ? readSet.photon$readsFromAlt() : null;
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

    /**
     * Which colortex each pass's programs reference, as a sampler (also under its legacy name) or an
     * image. The driver drops uniforms the shader never uses, so this is what the pass really reads, not
     * what its source declares.
     */
    @SuppressWarnings("deprecation")
    private static List<Set<Integer>> collectSamples(ImmutableList<?> passes, int targetCount) {
        List<Set<Integer>> result = new ArrayList<>(passes.size());
        var legacy = PackRenderTargetDirectives.LEGACY_RENDER_TARGETS;
        for (Object element : passes) {
            var pass = (CompositePassAccessor) element;
            List<Integer> programs = new ArrayList<>();
            if (pass.photon$program() != null) programs.add(pass.photon$program().getProgramId());
            if (pass.photon$computes() != null) {
                for (ComputeProgram compute : pass.photon$computes()) {
                    if (compute != null) programs.add(compute.getProgramId());
                }
            }
            Set<Integer> referenced = new HashSet<>();
            for (int k = 0; k < targetCount; k++) {
                for (int program : programs) {
                    if (references(program, "colortex" + k)
                            || (k < legacy.size() && references(program, legacy.get(k)))
                            || references(program, "colorimg" + k)) {
                        referenced.add(k);
                        break;
                    }
                }
            }
            result.add(Set.copyOf(referenced));
        }
        return result;
    }

    private static boolean references(int program, String uniform) {
        return GlStateManager._glGetUniformLocation(program, uniform) >= 0;
    }
}
