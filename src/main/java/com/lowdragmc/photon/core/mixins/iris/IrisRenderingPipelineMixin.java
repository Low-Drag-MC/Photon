package com.lowdragmc.photon.core.mixins.iris;

import com.lowdragmc.photon.client.compat.iris.internal.CompositeCutDispatcher;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The {@code final} cut: after the whole composite chain, before Iris' final pass. */
@Mixin(IrisRenderingPipeline.class)
public abstract class IrisRenderingPipelineMixin {

    @Inject(method = "finalizeLevelRendering",
            at = @At(value = "INVOKE", target = "Lnet/irisshaders/iris/pipeline/FinalPassRenderer;renderFinalPass()V"),
            require = 0)
    private void photon$beforeFinalPass(CallbackInfo ci) {
        CompositeCutDispatcher.beforeFinalPass((IrisRenderingPipeline) (Object) this);
    }
}
