package com.lowdragmc.photon.core.mixins.iris;

import com.lowdragmc.photon.client.compat.iris.internal.PackShadows;
import net.irisshaders.iris.mixin.LevelRendererAccessor;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.shadows.ShadowRenderer;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** After the entities, before what is translucent. */
@Mixin(value = ShadowRenderer.class, remap = false)
public abstract class ShadowRendererMixin {
    @Shadow
    @Final
    private float halfPlaneLength;
    @Shadow
    @Final
    private IrisRenderingPipeline pipeline;

    @Inject(method = "renderShadows", at = @At(value = "INVOKE", target = "Lnet/irisshaders/iris/shadows/ShadowRenderer;copyPreTranslucentDepth("
            + "Lnet/irisshaders/iris/mixin/LevelRendererAccessor;)V"), require = 0)
    private void photon$drawParticles(LevelRendererAccessor levelRenderer, Camera camera, CallbackInfo ci) {
        PackShadows.draw(pipeline, halfPlaneLength);
    }
}
