package com.lowdragmc.photon.core.mixins.iris;

import com.google.common.collect.ImmutableList;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.lowdragmc.photon.client.compat.iris.internal.CompositeCutDispatcher;
import net.irisshaders.iris.pipeline.CompositePass;
import net.irisshaders.iris.pipeline.CompositeRenderer;
import net.irisshaders.iris.targets.RenderTargets;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The composite cut hook. {@code renderAll()} fetches each pass with the loop's only
 * {@code ImmutableList.get(I)} (Iris 1.8.12), before that pass's computes, mipmap generation, viewport,
 * framebuffer bind and draw — so anything written at this point is seen by all of them. A cut after the
 * computes or the mipmaps would be missed by exactly the consumers that matter (bloom tiles, exposure).
 */
@Mixin(CompositeRenderer.class)
public abstract class CompositeRendererMixin {

    @Shadow
    @Final
    private CompositePass compositePass;

    @Shadow
    @Final
    private RenderTargets renderTargets;

    @WrapOperation(method = "renderAll",
            at = @At(value = "INVOKE", target = "Lcom/google/common/collect/ImmutableList;get(I)Ljava/lang/Object;"),
            require = 0)
    private Object photon$beforePass(ImmutableList<?> passes, int index, Operation<Object> original) {
        Object pass = original.call(passes, index);
        // begin / prepare / deferred run while Iris still overrides vanilla shaders; only composite is a cut
        if (compositePass == CompositePass.COMPOSITE) {
            CompositeCutDispatcher.beforeCompositePass(renderTargets, passes, pass, index);
        }
        return pass;
    }
}
