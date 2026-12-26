package com.lowdragmc.photon.client.compat.iris.internal;

import com.google.common.collect.ImmutableList;
import com.lowdragmc.photon.client.compat.iris.CompositeCuts;
import com.lowdragmc.photon.client.compat.iris.GlslReach;
import com.lowdragmc.photon.client.compat.iris.PackChain;
import com.lowdragmc.photon.client.compat.iris.SceneCutFinder;
import com.lowdragmc.photon.core.mixins.iris.CompositePassAccessor;
import com.lowdragmc.photon.core.mixins.iris.CompositeRendererAccessor;
import com.lowdragmc.photon.core.mixins.iris.IrisRenderingPipelineAccessor;
import net.irisshaders.iris.gl.program.Program;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.targets.RenderTargets;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

/**
 * How the pack gets from the scene to the screen, as steps that can be taken again: the pass with the tone curve,
 * and everything the picture goes through after it.
 */
final class PackDisplay implements AutoCloseable {
    private static final int SCREEN = -1;

    /**
     * @param cut   the cut at which it is taken again, right behind the pass itself; the final pass is taken right
     *              ahead of itself, for it draws the screen anew
     * @param reads the buffers it reads from their alt half
     * @param in    the buffer it takes the picture from; for the first step whoever begins it says which
     * @param out   the buffer it leaves the picture in, or {@link #SCREEN}
     * @param depth which of the depth textures it goes by, or -1
     */
    private record Link(String cut, PackStep step, Set<Integer> reads, int in, int out, int depth) {
    }

    private final RenderTargets targets;
    private final DepthStandIn depthStandIn = new DepthStandIn();
    private final String pass;
    private final List<Integer> inputs;
    private final List<Link> links = new ArrayList<>();

    /** @throws UnsupportedOperationException with the reason if one of the passes must not or cannot be drawn twice */
    PackDisplay(IrisRenderingPipeline pipeline, PackChain chain, SceneCutFinder.Display display) {
        var accessor = (IrisRenderingPipelineAccessor) pipeline;
        targets = accessor.photon$renderTargets();
        pass = display.pass();
        inputs = drawing(chain, pass).reads().stream().filter(k -> chain.format(k).colour()).sorted().toList();

        var finalPass = (FinalPassParts) accessor.photon$finalPassRenderer();
        ImmutableList<?> passes = ((CompositeRendererAccessor) accessor.photon$compositeRenderer()).photon$passes();
        var names = chain.passes().stream().map(PackChain.Pass::name).toList();
        for (int i = 0; i <= display.after().size(); i++) {
            var name = i == 0 ? pass : display.after().get(i - 1).pass();
            int in = i == 0 ? SCREEN : display.after().get(i - 1).colortex();
            int out = i == display.after().size() ? SCREEN : display.after().get(i).colortex();
            if (name.equals(CompositeCuts.FINAL)) {
                // without a final program Iris shows the buffer as it is
                if (finalPass.photon$program() == null) break;
                add(pipeline, chain, name, CompositeCuts.FINAL_DRAW, finalPass.photon$program(), 0, finalPass.photon$readsFromAlt(), in, SCREEN);
            } else {
                int index = names.indexOf(name);
                var parts = (CompositePassAccessor) passes.get(index);
                add(pipeline, chain, name, names.get(index + 1), parts.photon$program(), slot(name, parts, out),
                        parts.photon$stageReadsFromAlt(), in, out);
            }
        }
    }

    private static int slot(String name, CompositePassAccessor parts, int out) {
        if (parts.photon$program() == null) throw new UnsupportedOperationException(name + " draws nothing, it computes the picture");
        int[] drawn = parts.photon$drawBuffers();
        return IntStream.range(0, drawn.length).filter(i -> drawn[i] == out).findFirst()
                .orElseThrow(() -> new UnsupportedOperationException(name + " does not draw colortex" + out));
    }

    private void add(IrisRenderingPipeline pipeline, PackChain chain, String name, String cut, Program program, int slot,
                     Set<Integer> reads, int in, int out) {
        var harmless = cut.equals(CompositeCuts.FINAL_DRAW) ? GlslReach.Storage.OVERWRITTEN : GlslReach.Storage.UNTOUCHED;
        if (drawing(chain, name).storage().compareTo(harmless) > 0) {
            throw new UnsupportedOperationException(name + " keeps a record of its own");
        }
        if (chain.passes().stream().anyMatch(p -> p.name().equals(name) && !p.whole())) {
            throw new UnsupportedOperationException(name + " blends, or draws a part of the screen only");
        }
        var composites = (CompositeRendererAccessor) ((IrisRenderingPipelineAccessor) pipeline).photon$compositeRenderer();
        // the final pass has the same ones
        var replay = new PackReplay(program, pipeline.getCustomUniforms(), slot, composites.photon$customTextureIds().keySet());
        links.add(new Link(cut, new PackStep(replay, depthStandIn), reads, in, out, replay.depth()));
    }

    private static PackChain.Program drawing(PackChain chain, String pass) {
        return chain.passes().stream().filter(p -> p.name().equals(pass)).flatMap(p -> p.programs().stream())
                .filter(p -> !p.compute()).findFirst()
                .orElseThrow(() -> new UnsupportedOperationException(pass + " draws nothing, it computes the picture"));
    }

    /** The one with the tone curve. */
    String pass() {
        return pass;
    }

    int steps() {
        return links.size();
    }

    /** The step to be taken at this cut, or -1. */
    int stepAt(String cut) {
        for (int i = 0; i < links.size(); i++) {
            if (links.get(i).cut.equals(cut)) return i;
        }
        return -1;
    }

    /** Whether the pack's own drawing of the first step is there to compare with. */
    boolean isDrawn() {
        return !links.getFirst().cut.equals(CompositeCuts.FINAL_DRAW);
    }

    /** The colour buffers the pass with the tone curve reads. */
    List<Integer> inputs() {
        return inputs;
    }

    boolean isAsLargeAsScreen(int colortex) {
        var target = targets.get(colortex);
        var screen = PackStep.screen();
        return target != null && target.getWidth() == screen.width && target.getHeight() == screen.height;
    }

    /** A pass that draws something smaller or larger has the squares in other places. */
    boolean staysAsLargeAsScreen() {
        return links.stream().allMatch(link -> link.out == SCREEN || isAsLargeAsScreen(link.out));
    }

    /** What the pass with the tone curve reads as this colour buffer. */
    int input(int colortex) {
        return half(colortex, links.getFirst().reads.contains(colortex));
    }

    /** The depth texture the pass with the tone curve goes by, or 0. */
    int depthTexture() {
        return CompositeCutRegistry.depthTexture(targets, links.getFirst().depth);
    }

    /** The first step, begun with one of {@link #inputs()}. */
    PackStep first(int input) {
        return begin(links.getFirst(), input);
    }

    /** A later step, begun with the buffer it takes the picture from. */
    PackStep step(int step) {
        return begin(links.get(step), links.get(step).in);
    }

    private PackStep begin(Link link, int in) {
        int out = link.out == SCREEN ? PackStep.screen().getColorTextureId()
                // the half it does not read
                : half(link.out, !link.reads.contains(link.out));
        link.step.begin(half(in, link.reads.contains(in)), out);
        return link.step;
    }

    private int half(int colortex, boolean alt) {
        return CompositeCutRegistry.half(targets, colortex, alt);
    }

    void end() {
        links.forEach(link -> link.step.end());
    }

    /** Between frames: what is not needed as long as nothing is measured. */
    void freeCopies() {
        links.forEach(link -> link.step.freeCopies());
        depthStandIn.close();
    }

    @Override
    public void close() {
        links.forEach(link -> link.step.close());
        depthStandIn.close();
    }
}
