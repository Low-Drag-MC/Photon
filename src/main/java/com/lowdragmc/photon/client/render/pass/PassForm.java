package com.lowdragmc.photon.client.render.pass;

import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.render.PhotonPipelines;
import com.lowdragmc.photon.client.render.PremultipliedBlendPlan;
import com.lowdragmc.photon.client.render.StackedDistortion;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.CompareOp;
import net.minecraft.resources.ResourceKey;
import net.neoforged.neoforge.client.pipeline.PipelineModifier;
import net.neoforged.neoforge.client.stencil.StencilOperation;
import net.neoforged.neoforge.client.stencil.StencilPerFaceTest;
import net.neoforged.neoforge.client.stencil.StencilTest;
import org.lwjgl.opengl.GL14;

import java.util.Objects;
import java.util.Optional;

/**
 * The half of a draw's pipeline state that belongs to the pass drawing it, not to its material — what a modern
 * renderer folds into the pipeline state object as "material × pass". A draw brings its material's pipeline as
 * authored; the pass it lands in draws it as the form its target needs: accumulated into the deferred layer, opening a
 * portal, clipped by one. A material is never asked for a variant of itself, and a draw need not know where it goes.
 * <p>
 * Each form is a NeoForge {@link PipelineModifier} too ({@link #key}), so a render type Photon cannot draw itself — a
 * third-party material's, drawn by its own {@code RenderType.draw} — is drawn as the very pipeline Photon's own draws
 * take ({@link PassState#drawForeign}). Derived and cached by {@link PassForms}; render thread.
 */
public enum PassForm {
    /**
     * Into the transparent deferred layer: the blend rewritten to accumulate premultiplied coverage
     * ({@link PremultipliedBlendPlan#premultiply}). A stacked distortion keeps its own: it adds into the distortion
     * sum, not into the layer.
     */
    LAYER("fx_layer") {
        @Override
        RenderPipeline derive(RenderPipeline base) {
            if (StackedDistortion.isStacked(base)) {
                return base;
            }
            var color = base.getColorTargetState();
            var blend = color.blendFunction().orElse(null);
            var equation = PhotonPipelines.blendEquation(base);
            var layer = PremultipliedBlendPlan.premultiply(blend, equation);
            if (Objects.equals(layer.function(), blend) && layer.equation() == equation) {
                return base; // it already accumulates as authored
            }
            var derived = builder(base).withColorTargetState(
                    new ColorTargetState(Optional.ofNullable(layer.function()), color.writeMask())).build();
            return PhotonPipelines.withBlendEquation(derived, layer.equation());
        }
    },
    /**
     * A portal mask into its group's coverage: blending by {@code GL_MAX} whatever the material blends like, so the
     * coverage is the most alpha it draws anywhere; depth-tested a little nearer, so a mask lying on what it opens
     * still passes. What it covers is no distortion, whatever it is drawn with.
     */
    PORTAL_COVERAGE("portal_coverage") {
        @Override
        RenderPipeline derive(RenderPipeline base) {
            var builder = builder(base)
                    // the factors do nothing under MAX, but the blend must be on for the equation to apply
                    .withColorTargetState(new ColorTargetState(Optional.of(BlendFunction.ADDITIVE),
                            ColorTargetState.WRITE_ALL))
                    .withoutStencilTest();
            var state = base.getDepthStencilState();
            if (state != null) {
                builder.withDepthStencilState(new DepthStencilState(state.depthTest(), state.writeDepth(), -1f, -4f));
            }
            return PhotonPipelines.withBlendEquation(builder.build(), GL14.GL_MAX);
        }
    },
    /** Only inside the open portal the pass names ({@link StencilReference}). */
    PORTAL_INSIDE("portal_inside") {
        @Override
        RenderPipeline derive(RenderPipeline base) {
            return stencilled(this, base, CompareOp.EQUAL);
        }
    },
    /** Only outside the open portal the pass names. */
    PORTAL_OUTSIDE("portal_outside") {
        @Override
        RenderPipeline derive(RenderPipeline base) {
            return stencilled(this, base, CompareOp.NOT_EQUAL);
        }
    };

    /** The stencil has 8 bits. */
    public static final int STENCIL_MASK = 0xFF;

    /** Registered with NeoForge under {@code photon:<name>} ({@link PassForms#register}). */
    public final ResourceKey<PipelineModifier> key;

    PassForm(String name) {
        this.key = ResourceKey.create(PipelineModifier.MODIFIERS_KEY, Photon.id(name));
    }

    /** {@code base} in this form — {@code base} itself when the form changes nothing about it. Uncached. */
    abstract RenderPipeline derive(RenderPipeline base);

    /** Named as NeoForge names a modifier's result, so the form is the very pipeline a modified draw asks for. */
    RenderPipeline.Builder builder(RenderPipeline base) {
        return base.toBuilder().withLocation(
                base.getLocation().withSuffix("/transform/" + key.identifier().toString().replace(':', '/')));
    }

    /** KEEP everywhere: the write mask stays full, so no later clear of someone else's stencil finds it masked. */
    private static RenderPipeline stencilled(PassForm form, RenderPipeline base, CompareOp compare) {
        return PhotonPipelines.withBlendEquation(form.builder(base)
                .withStencilTest(new StencilTest(new StencilPerFaceTest(StencilOperation.KEEP, StencilOperation.KEEP,
                        StencilOperation.KEEP, compare), STENCIL_MASK, STENCIL_MASK, StencilReference.DYNAMIC))
                .build(), PhotonPipelines.blendEquation(base));
    }
}
