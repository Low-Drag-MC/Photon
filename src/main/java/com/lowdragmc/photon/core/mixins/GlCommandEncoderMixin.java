package com.lowdragmc.photon.core.mixins;

import com.lowdragmc.photon.client.render.pass.StencilReference;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * The stencil reference as dynamic draw state ({@link StencilReference}): where the encoder sets up a draw's stencil
 * test from its pipeline, a reference of {@link StencilReference#DYNAMIC} becomes the one the drawing pass set.
 */
@Mixin(targets = "com.mojang.blaze3d.opengl.GlCommandEncoder")
public abstract class GlCommandEncoderMixin {

    @ModifyArg(method = "trySetup", index = 1, at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/opengl/GlStateManager;_stencilFunc(III)V"))
    private int photon$stencilReference(int reference) {
        return StencilReference.resolve(reference);
    }

    @ModifyArg(method = "trySetup", index = 1, at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/opengl/GlStateManager;_stencilFuncFront(III)V"))
    private int photon$stencilReferenceFront(int reference) {
        return StencilReference.resolve(reference);
    }

    @ModifyArg(method = "trySetup", index = 1, at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/opengl/GlStateManager;_stencilFuncBack(III)V"))
    private int photon$stencilReferenceBack(int reference) {
        return StencilReference.resolve(reference);
    }
}
