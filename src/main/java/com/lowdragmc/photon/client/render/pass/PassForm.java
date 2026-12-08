package com.lowdragmc.photon.client.render.pass;

import com.lowdragmc.photon.client.render.PhotonPipelines;
import com.lowdragmc.photon.client.render.PremultipliedBlendPlan;
import com.lowdragmc.photon.client.render.StackedDistortion;
import com.lowdragmc.photon.client.render.portal.PortalStencil;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.BlendFactor;
import com.mojang.renderpearl.api.pipeline.BlendOp;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import net.neoforged.neoforge.client.stencil.StencilOperation;
import net.neoforged.neoforge.client.stencil.StencilPerFaceTest;
import net.neoforged.neoforge.client.stencil.StencilTest;

import java.util.Optional;

/**
 * The half of a draw's pipeline state that belongs to the pass drawing it, not to its material — what a modern
 * renderer folds into the pipeline state object as "material × pass". A draw brings its material's pipeline as
 * authored; the pass it lands in draws it as the form its target needs: accumulated into the deferred layer, opening a
 * portal, clipped by one. A material is never asked for a variant of itself, and a draw need not know where it goes.
 * <p>
 * Every form is plain pipeline state, which both backends take as it is: the layer's premultiplied blend, the
 * coverage's {@link BlendOp#MAX}, and a stencil test whose reference — the portal's id — is part of the pipeline, as
 * NeoForge's {@link StencilTest} has it. A portal form is therefore derived per id ({@link PassForms#apply}); ids are
 * handed out per pass from 1, so a frame with one portal group derives one of each. Render thread.
 */
public enum PassForm {
    /**
     * Into the transparent deferred layer: the blend rewritten to accumulate premultiplied coverage
     * ({@link PremultipliedBlendPlan#premultiply}). A stacked distortion keeps its own: it adds into the distortion
     * sum, not into the layer.
     */
    LAYER("fx_layer") {
        @Override
        RenderPipeline derive(RenderPipeline base, int reference) {
            var targets = base.getColorTargetStates();
            if (StackedDistortion.isStacked(base) || targets.isEmpty() || targets.getFirst() == null) {
                return base;
            }
            var color = targets.getFirst();
            var blend = color.blendFunction().orElse(null);
            var layer = PremultipliedBlendPlan.premultiply(blend);
            if (layer.equals(blend)) {
                return base; // it already accumulates as authored
            }
            return builder(base, reference)
                    .withColorTargetState(0, new ColorTargetState(Optional.of(layer), color.format(), color.writeMask()))
                    .build();
        }
    },
    /**
     * A portal mask into its group's coverage ({@link PortalStencil#COVERAGE_FORMAT}): blending by {@link BlendOp#MAX}
     * whatever the material blends like, so the coverage is the most alpha it draws anywhere; depth-tested a little
     * nearer (a positive bias under reverse-Z), so a mask lying on what it opens still passes. What it covers is no
     * distortion, whatever it is drawn with. Its stencil test passes everywhere and keeps the stencil
     * ({@link #UNTESTED}): it draws over the portal's depth-stencil.
     */
    PORTAL_COVERAGE("portal_coverage") {
        @Override
        RenderPipeline derive(RenderPipeline base, int reference) {
            return builder(base, reference)
                    .withColorTargetState(0, new ColorTargetState(Optional.of(COVERAGE_BLEND),
                            PortalStencil.COVERAGE_FORMAT, ColorTargetState.WRITE_ALL))
                    .withDepthStencilState(depthState(base, UNTESTED, true))
                    .build();
        }
    },
    /**
     * Over the portal's depth-stencil but clipped by no portal: what lies outside a group none of whose portals
     * opened, which is everywhere. The stencil test passes everywhere and keeps the stencil ({@link #UNTESTED}).
     */
    PORTAL_UNCLIPPED("portal_unclipped") {
        @Override
        RenderPipeline derive(RenderPipeline base, int reference) {
            return clipped(this, base, 0, UNTESTED);
        }
    },
    /** Only inside the open portal whose id is the reference. */
    PORTAL_INSIDE("portal_inside") {
        @Override
        RenderPipeline derive(RenderPipeline base, int reference) {
            return clipped(this, base, reference, stencilTest(CompareOp.EQUAL, reference));
        }
    },
    /** Only outside the open portal whose id is the reference. */
    PORTAL_OUTSIDE("portal_outside") {
        @Override
        RenderPipeline derive(RenderPipeline base, int reference) {
            return clipped(this, base, reference, stencilTest(CompareOp.NOT_EQUAL, reference));
        }
    };

    /** The stencil has 8 bits. */
    public static final int STENCIL_MASK = 0xFF;
    /**
     * Passes everywhere and writes nothing, for what draws over the portal's depth-stencil unclipped. Not the same as
     * no test: Vulkan binds a pipeline's stencil variant into a pass whose depth has a stencil, and builds that variant
     * only for a pipeline with a stencil test.
     */
    public static final StencilTest UNTESTED = stencilTest(CompareOp.ALWAYS_PASS, 0);
    /** The factors do nothing under MAX: the result is the larger of source and destination, per channel. */
    private static final BlendFunction COVERAGE_BLEND = new BlendFunction(BlendFactor.ONE, BlendFactor.ONE, BlendOp.MAX);

    /** What a derived pipeline's location ends with. */
    private final String suffix;

    PassForm(String name) {
        this.suffix = "/form/" + name;
    }

    /** Whether the form clips by a portal's stencil, and so is derived per portal id. */
    public boolean stencilled() {
        return this == PORTAL_INSIDE || this == PORTAL_OUTSIDE;
    }

    /** {@code base} in this form — {@code base} itself when the form changes nothing about it. Uncached. */
    abstract RenderPipeline derive(RenderPipeline base, int reference);

    /** A builder of {@code base} named after the form. */
    RenderPipeline.Builder builder(RenderPipeline base, int reference) {
        return PhotonPipelines.copyOf(base,
                base.getLocation().withSuffix(stencilled() ? suffix + "_" + reference : suffix));
    }

    /** KEEP everywhere: the write mask stays full, so no later clear of someone else's stencil finds it masked. */
    private static StencilTest stencilTest(CompareOp compare, int reference) {
        return new StencilTest(new StencilPerFaceTest(StencilOperation.KEEP, StencilOperation.KEEP,
                StencilOperation.KEEP, compare), STENCIL_MASK, STENCIL_MASK, reference);
    }

    private static RenderPipeline clipped(PassForm form, RenderPipeline base, int reference, StencilTest stencil) {
        return form.builder(base, reference).withDepthStencilState(depthState(base, stencil, false)).build();
    }

    /**
     * {@code base}'s depth state with {@code stencil}: its depth test and write as they are, a base that never tests
     * depth still not testing it. {@code nearer}: biased towards the eye (reverse-Z), else with the base's own bias.
     */
    private static DepthStencilState depthState(RenderPipeline base, StencilTest stencil, boolean nearer) {
        var state = base.getDepthStencilState();
        if (state == null) return new DepthStencilState(CompareOp.ALWAYS_PASS, false, 0f, 0f, stencil);
        return nearer ? new DepthStencilState(state.depthTest(), state.writeDepth(), 1f, 4f, stencil)
                : new DepthStencilState(state.depthTest(), state.writeDepth(), state.depthBiasScaleFactor(),
                state.depthBiasConstant(), stencil);
    }
}
