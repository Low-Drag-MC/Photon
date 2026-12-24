package com.lowdragmc.photon.client.render.pass;

import com.lowdragmc.photon.client.render.PhotonPipelines;
import com.lowdragmc.photon.client.render.PremultipliedBlendPlan;
import com.lowdragmc.photon.client.render.StackedDistortion;
import com.lowdragmc.photon.client.render.portal.PortalStencil;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.BlendFactor;
import com.mojang.renderpearl.api.pipeline.BlendOp;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.StencilTest;

import java.util.Optional;
import javax.annotation.Nullable;

/**
 * The half of a draw's pipeline state that belongs to the pass drawing it, not to its material — what a modern
 * renderer folds into the pipeline state object as "material × pass". A draw brings its material's pipeline as
 * authored; the pass it lands in draws it as the form its target needs: accumulated into the deferred layer, opening a
 * portal, clipped by one. A material is never asked for a variant of itself, and a draw need not know where it goes.
 * <p>
 * Every form is plain pipeline state: the layer's premultiplied blend, the coverage's {@link BlendOp#MAX}, and a
 * {@link StencilTest} whose reference — the portal's id — is part of the pipeline. A portal form is therefore derived
 * per id ({@link PassForms#apply}); ids are handed out per pass from 1, so a frame with one portal group derives one of
 * each. Render thread.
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
                    .withColorTargetState(0, new ColorTargetState(Optional.of(layer), color.writeMask()))
                    .build();
        }
    },
    /**
     * A portal mask into its group's coverage ({@link PortalStencil}): blending by {@link BlendOp#MAX} whatever the
     * material blends like, so the coverage is the most alpha it draws anywhere; depth-tested a little nearer (a
     * positive bias under reverse-Z), so a mask lying on what it opens still passes. What it covers is no distortion,
     * whatever it is drawn with.
     */
    PORTAL_COVERAGE("portal_coverage") {
        @Override
        RenderPipeline derive(RenderPipeline base, int reference) {
            return builder(base, reference)
                    .withColorTargetState(0, new ColorTargetState(COVERAGE_BLEND))
                    .withDepthStencilState(depthState(base, null, true))
                    .build();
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

    /** Reads the stencil and keeps it, whichever way a face is turned. */
    private static StencilTest stencilTest(CompareOp compare, int reference) {
        var face = new StencilTest.PerFace(StencilTest.Op.KEEP, StencilTest.Op.KEEP, StencilTest.Op.KEEP, compare,
                (byte) 0xFF, (byte) 0, (byte) reference);
        return new StencilTest(face, face);
    }

    private static RenderPipeline clipped(PassForm form, RenderPipeline base, int reference, StencilTest stencil) {
        return form.builder(base, reference).withDepthStencilState(depthState(base, stencil, false)).build();
    }

    /**
     * {@code base}'s depth state with {@code stencil}: its depth test and write as they are, a base that never tests
     * depth still not testing it. {@code nearer}: biased towards the eye (reverse-Z), else with the base's own bias.
     */
    private static DepthStencilState depthState(RenderPipeline base, @Nullable StencilTest stencil, boolean nearer) {
        var state = base.getDepthStencilState();
        if (state == null) return new DepthStencilState(CompareOp.ALWAYS_PASS, false, 0f, 0f, stencil);
        return nearer ? new DepthStencilState(state.depthTest(), state.writeDepth(), 1f, 4f, stencil)
                : new DepthStencilState(state.depthTest(), state.writeDepth(), state.depthBiasScaleFactor(),
                state.depthBiasConstant(), stencil);
    }
}
