package com.lowdragmc.photon.core.mixins.accessor;

import com.mojang.blaze3d.pipeline.PipelineCache;
import com.mojang.blaze3d.pipeline.ShaderSource;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

/**
 * The pipeline cache of a shader reload: what it has compiled, and the shader source it compiles against — the
 * sources {@code CustomShaderAdapter} reads a custom shader's GLSL from.
 */
@Mixin(PipelineCache.class)
public interface PipelineCacheAccessor {
    @Accessor("cache")
    Map<PipelineCache.Key, CompiledRenderPipeline> photon$cache();

    @Accessor("shaderSource")
    ShaderSource photon$shaderSource();
}
