package com.lowdragmc.photon.core.mixins.iris;

import com.google.common.collect.ImmutableSet;
import com.llamalad7.mixinextras.sugar.Local;
import com.lowdragmc.photon.client.compat.iris.internal.FinalPassReadSet;
import net.irisshaders.iris.pipeline.FinalPassRenderer;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps the final pass's flip snapshot (the constructor's {@code flippedBuffers}). The only other copy
 * sits in a field of a private class no accessor can name, and packs without {@code final.fsh} have
 * none at all.
 */
@Mixin(FinalPassRenderer.class)
public abstract class FinalPassRendererMixin implements FinalPassReadSet {

    @Unique
    private @Nullable ImmutableSet<Integer> photon$finalReadsFromAlt;

    @Inject(method = "<init>", at = @At("RETURN"), require = 0)
    private void photon$keepFinalFlips(CallbackInfo ci,
                                       @Local(argsOnly = true, ordinal = 0) ImmutableSet<Integer> flippedBuffers) {
        photon$finalReadsFromAlt = flippedBuffers;
    }

    @Override
    public @Nullable ImmutableSet<Integer> photon$readsFromAlt() {
        return photon$finalReadsFromAlt;
    }
}
