package com.lowdragmc.photon.client.compat.iris.internal;

import com.lowdragmc.photon.client.compat.iris.CompositeCuts;
import com.lowdragmc.photon.client.compat.iris.GlslReach;
import com.lowdragmc.photon.client.compat.iris.PackChain;
import com.lowdragmc.photon.core.mixins.iris.CompositePassAccessor;
import com.lowdragmc.photon.core.mixins.iris.CompositeRendererAccessor;
import com.lowdragmc.photon.core.mixins.iris.IrisRenderingPipelineAccessor;
import com.mojang.blaze3d.platform.GlStateManager;
import net.irisshaders.iris.gl.blending.BlendModeOverride;
import net.irisshaders.iris.gl.framebuffer.ViewportData;
import net.irisshaders.iris.gl.program.ComputeProgram;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.shaderpack.loading.ProgramArrayId;
import net.irisshaders.iris.shaderpack.loading.ProgramId;
import net.irisshaders.iris.shaderpack.programs.ComputeSource;
import net.irisshaders.iris.shaderpack.programs.ProgramSet;
import net.irisshaders.iris.shaderpack.programs.ProgramSource;
import net.irisshaders.iris.shaderpack.properties.PackRenderTargetDirectives;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Collects a {@link PackChain}. What a program samples is asked of the linked program, where the compiler has
 * dropped everything unused; what it stores to and which functions it runs only the source can say.
 */
final class PackChainReader {
    private static final List<String> SHADOW_MAPS = Stream.concat(
            Stream.of("shadow", "watershadow", "shadowcolor", "shadowtex0", "shadowtex0HW", "shadowtex1", "shadowtex1HW"),
            IntStream.range(0, 8).boxed().flatMap(i -> Stream.of("shadowcolor" + i, "shadowcolorimg" + i))).toList();

    private final IrisRenderingPipelineAccessor pipeline;
    private final ProgramSet pack;
    private final int bufferCount;
    // samplers a pack texture stands in for, until the buffer of that name is written in the chain
    private final Set<String> replaced;

    private PackChainReader(IrisRenderingPipelineAccessor pipeline, ProgramSet pack) {
        this.pipeline = pipeline;
        this.pack = pack;
        this.bufferCount = pipeline.photon$renderTargets().getRenderTargetCount();
        this.replaced = ((CompositeRendererAccessor) pipeline.photon$compositeRenderer()).photon$customTextureIds().keySet();
    }

    static @Nullable PackChain read(IrisRenderingPipeline pipeline) {
        var accessor = (IrisRenderingPipelineAccessor) pipeline;
        for (var id : ProgramId.values()) {
            var source = accessor.photon$resolver().resolveNullable(id);
            if (source != null) return new PackChainReader(accessor, source.getParent()).read();
        }
        return null;
    }

    private @Nullable PackChain read() {
        var passes = passes();
        if (passes == null) return null;
        Map<Integer, PackChain.Format> formats = new HashMap<>();
        for (int k = 0; k < bufferCount; k++) {
            var target = pipeline.photon$renderTargets().get(k);
            if (target != null) formats.put(k, PackChain.Format.of(target.getInternalFormat().getGlFormat()));
        }
        Set<Integer> drawn = new HashSet<>();
        for (var id : ProgramId.values()) {
            if (id.getSourceName().startsWith("gbuffers_")) pack.get(id).ifPresent(source -> addWritten(source, drawn));
        }
        Set<Integer> lit = new HashSet<>();
        for (var id : List.of(ProgramArrayId.Begin, ProgramArrayId.Prepare, ProgramArrayId.Deferred)) {
            for (var source : pack.getComposite(id)) {
                if (source != null && source.isValid()) addWritten(source, lit);
            }
            for (var slot : pack.getCompute(id)) {
                for (var source : slot) {
                    if (source != null) lit.addAll(imagesStored(source.getSource().orElse("")));
                }
            }
        }
        Set<Integer> kept = new HashSet<>();
        pack.getPackDirectives().getRenderTargetDirectives().getRenderTargetSettings().forEach((k, settings) -> {
            if (!settings.shouldClear()) kept.add(k);
        });
        return new PackChain(passes, formats, drawn, lit, kept);
    }

    private static void addWritten(ProgramSource source, Set<Integer> written) {
        for (int k : source.getDirectives().getDrawBuffers()) written.add(k);
        written.addAll(imagesStored(source.getFragmentSource().orElse("")));
    }

    private static Set<Integer> imagesStored(String source) {
        return source.contains("colorimg") ? GlslReach.of(source).storedImages() : Set.of();
    }

    /** Pairs Iris' passes with the sources they were built from, walking the sources as Iris does; null when they differ. */
    private @Nullable List<PackChain.Pass> passes() {
        var renderer = pipeline.photon$compositeRenderer();
        var built = ((CompositeRendererAccessor) renderer).photon$passes();
        var finalReads = CompositeCutRegistry.finalReadsFromAlt(pipeline.photon$finalPassRenderer());
        if (finalReads == null) return null;
        var sources = pack.getComposite(ProgramArrayId.Composite);
        var computes = pack.getCompute(ProgramArrayId.Composite);
        List<PackChain.Pass> result = new ArrayList<>();
        int next = 0;
        for (int i = 0; i < sources.length; i++) {
            var slot = i < computes.length && computes[i] != null ? computes[i] : new ComputeSource[0];
            var source = sources[i] != null && sources[i].isValid() ? sources[i] : null;
            if (source == null && slot.length == 0) continue;
            if (next == built.size()) return null;
            var pass = (CompositePassAccessor) built.get(next);
            if (source != null && !source.getName().equals(pass.photon$name())) return null;
            var flipped = pass.photon$flippedAtLeastOnce();
            result.add(pass(pass.photon$name(), CompositeCutRegistry.readsFromAltAt(built, next, finalReads), source,
                    pass.photon$program() == null ? 0 : pass.photon$program().getProgramId(), slot, pass.photon$computes(),
                    flipped == null ? Set.of() : flipped));
            next++;
        }
        if (next != built.size()) return null;

        var last = (FinalPassParts) pipeline.photon$finalPassRenderer();
        var source = pack.get(ProgramId.Final).orElse(null);
        if (source == null) {
            // without a final program Iris shows colortex0 as it is
            var copy = new PackChain.Program(false, Set.of(0), Set.of(), false, GlslReach.Storage.UNTOUCHED, Set.of());
            result.add(new PackChain.Pass(CompositeCuts.FINAL, finalReads, Set.of(), true, List.of(copy)));
        } else {
            if (last.photon$program() == null) return null;
            var pass = pass(CompositeCuts.FINAL, finalReads, source, last.photon$program().getProgramId(),
                    pack.getFinalCompute(), last.photon$computes(), renderer.getFlippedAtLeastOnceFinal());
            // Iris heeds neither blend mode nor viewport here
            result.add(new PackChain.Pass(CompositeCuts.FINAL, finalReads, Set.of(), true, pass.programs()));
        }
        return result;
    }

    private PackChain.Pass pass(String name, Set<Integer> readsFromAlt, @Nullable ProgramSource source, int program,
                                ComputeSource[] computeSources, ComputeProgram @Nullable [] computes,
                                Set<Integer> writtenBefore) {
        List<PackChain.Program> programs = new ArrayList<>();
        Set<Integer> draws = new HashSet<>();
        boolean whole = true;
        if (source != null) {
            var directives = source.getDirectives();
            for (int k : directives.getDrawBuffers()) draws.add(k);
            whole = directives.getBlendModeOverride().orElse(BlendModeOverride.OFF) == BlendModeOverride.OFF
                    && directives.getViewportScale().equals(ViewportData.defaultValue());
            programs.add(program(false, program, source.getFragmentSource().orElse(""),
                    source.getVertexSource().orElse(""), writtenBefore));
        }
        for (int i = 0; computes != null && i < computes.length; i++) {
            if (computes[i] == null) continue;
            programs.add(program(true, computes[i].getProgramId(), computeSources[i].getSource().orElse(""), "",
                    writtenBefore));
        }
        return new PackChain.Pass(name, Set.copyOf(readsFromAlt), draws, whole, programs);
    }

    private PackChain.Program program(boolean compute, int id, String source, String vertexSource,
                                      Set<Integer> writtenBefore) {
        var code = GlslReach.of(source);
        var vertexCode = vertexSource.contains("colorimg") || vertexSource.contains("buffer") ? GlslReach.of(vertexSource)
                : GlslReach.NOTHING;
        Set<Integer> reads = new HashSet<>(code.loadedImages());
        reads.addAll(vertexCode.loadedImages());
        for (int k = 0; k < bufferCount; k++) {
            if (samples(id, k, writtenBefore.contains(k))) reads.add(k);
        }
        Set<Integer> stores = new HashSet<>(code.storedImages());
        stores.addAll(vertexCode.storedImages());
        return new PackChain.Program(compute, reads, stores, has(id, SHADOW_MAPS),
                code.storage(source).and(vertexCode.storage(vertexSource)), code.functions());
    }

    @SuppressWarnings("deprecation")
    private boolean samples(int program, int k, boolean written) {
        List<String> names = new ArrayList<>(3);
        names.add("colortex" + k);
        if (k < PackRenderTargetDirectives.LEGACY_RENDER_TARGETS.size()) {
            names.add(PackRenderTargetDirectives.LEGACY_RENDER_TARGETS.get(k));
        }
        if (!written && names.stream().anyMatch(replaced::contains)) return false;
        // Iris renames a pack's gcolor, and a sampler it has no texture for reads unit 0, where colortex0 is
        if (k == 0) names.add("gtexture");
        return has(program, names);
    }

    private static boolean has(int program, Collection<String> uniforms) {
        for (String uniform : uniforms) {
            if (GlStateManager._glGetUniformLocation(program, uniform) >= 0) return true;
        }
        return false;
    }
}
