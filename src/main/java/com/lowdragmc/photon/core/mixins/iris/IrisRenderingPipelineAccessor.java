package com.lowdragmc.photon.core.mixins.iris;

import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.shaderpack.properties.PackDirectives;
import net.irisshaders.iris.targets.RenderTargets;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(IrisRenderingPipeline.class)
public interface IrisRenderingPipelineAccessor {
    @Accessor("renderTargets")
    RenderTargets photon$renderTargets();

    /** Names the pack's scene colour ({@code getFallbackTex}). */
    @Accessor("packDirectives")
    PackDirectives photon$packDirectives();

    @Accessor("isRenderingWorld")
    boolean photon$isRenderingWorld();
}
