package com.lowdragmc.photon.core.mixins.iris;

import com.google.common.collect.ImmutableSet;
import com.llamalad7.mixinextras.sugar.Local;
import com.lowdragmc.photon.client.compat.iris.CompositeCuts;
import com.lowdragmc.photon.client.compat.iris.internal.CompositeCutDispatcher;
import com.lowdragmc.photon.client.compat.iris.internal.FinalPassParts;
import net.irisshaders.iris.gl.program.ComputeProgram;
import net.irisshaders.iris.gl.program.Program;
import net.irisshaders.iris.pipeline.FinalPassRenderer;
import net.irisshaders.iris.targets.RenderTargets;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Keeps the final pass's flip snapshot (the constructor's {@code flippedBuffers}) and its programs. The only
 * other copies sit in fields of a private class no accessor can name.
 */
@Mixin(FinalPassRenderer.class)
public abstract class FinalPassRendererMixin implements FinalPassParts {

    @Shadow
    @Final
    private RenderTargets renderTargets;

    @Unique
    private @Nullable ImmutableSet<Integer> photon$finalReadsFromAlt;
    @Unique
    private @Nullable Program photon$finalProgram;
    @Unique
    private ComputeProgram @Nullable [] photon$finalComputes;

    @Inject(method = "<init>", at = @At("RETURN"), require = 0)
    private void photon$keepFinalFlips(CallbackInfo ci,
                                       @Local(argsOnly = true, ordinal = 0) ImmutableSet<Integer> flippedBuffers) {
        photon$finalReadsFromAlt = flippedBuffers;
    }

    @Inject(method = "createProgram", at = @At("RETURN"), require = 0)
    private void photon$keepFinalProgram(CallbackInfoReturnable<Program> cir) {
        photon$finalProgram = cir.getReturnValue();
    }

    @Inject(method = "createComputes", at = @At("RETURN"), require = 0)
    private void photon$keepFinalComputes(CallbackInfoReturnable<ComputeProgram[]> cir) {
        photon$finalComputes = cir.getReturnValue();
    }

    /** The {@link CompositeCuts#FINAL_DRAW} cut. */
    @Inject(method = "renderFinalPass",
            at = @At(value = "INVOKE", target = "Lnet/irisshaders/iris/gl/program/Program;use()V"), require = 0)
    private void photon$beforeFinalDraw(CallbackInfo ci) {
        CompositeCutDispatcher.beforeFinalDraw(renderTargets, photon$finalReadsFromAlt);
    }

    @Override
    public @Nullable ImmutableSet<Integer> photon$readsFromAlt() {
        return photon$finalReadsFromAlt;
    }

    @Override
    public @Nullable Program photon$program() {
        return photon$finalProgram;
    }

    @Override
    public ComputeProgram @Nullable [] photon$computes() {
        return photon$finalComputes;
    }
}
