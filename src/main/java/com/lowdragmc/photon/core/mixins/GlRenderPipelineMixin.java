package com.lowdragmc.photon.core.mixins;

import com.mojang.renderpearl.api.pipeline.StencilTest;
import org.jspecify.annotations.Nullable;
import org.lwjgl.opengl.GL33C;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Turns the stencil test on for a pipeline that has one, and off for the next that has none, as 26.3 did: 26.4 sets
 * the test's functions and never enables it, so on OpenGL a stencil portal would clip nothing.
 */
@Mixin(targets = "com.mojang.renderpearl.backend.opengl.GlRenderPipeline")
public abstract class GlRenderPipelineMixin {

    /** Whether the last pipeline bound left the test on. */
    @Unique
    private static boolean photon$stencilOn;

    @Shadow
    @Final
    private @Nullable StencilTest stencilTest;

    @Inject(method = "bind", at = @At("TAIL"))
    private void photon$enableStencilTest(CallbackInfo ci) {
        var on = stencilTest != null;
        if (on == photon$stencilOn) return;
        photon$stencilOn = on;
        if (on) {
            GL33C.glEnable(GL33C.GL_STENCIL_TEST);
        } else {
            GL33C.glDisable(GL33C.GL_STENCIL_TEST);
        }
    }
}
