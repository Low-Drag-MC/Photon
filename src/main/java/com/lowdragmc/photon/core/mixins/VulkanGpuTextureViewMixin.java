package com.lowdragmc.photon.core.mixins;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.lwjgl.vulkan.VK12;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A view of a depth-stencil texture selects its depth alone, as it did up to 26.3. 26.4 selects both aspects, which
 * Vulkan does not allow a sampled view: NVIDIA then hands the shader the stencil, so a stencil portal's depth could not
 * be read. An attachment ignores the aspects: it keeps its stencil.
 */
@Mixin(targets = "com.mojang.renderpearl.backend.vulkan.VulkanGpuTextureView")
public abstract class VulkanGpuTextureViewMixin {

    @ModifyExpressionValue(method = "<init>", at = @At(value = "INVOKE",
            target = "Lcom/mojang/renderpearl/backend/vulkan/VulkanConst;formatAspectMask(Lcom/mojang/renderpearl/api/GpuFormat;)I"))
    private int photon$sampleDepth(int aspects) {
        return (aspects & VK12.VK_IMAGE_ASPECT_DEPTH_BIT) != 0 ? VK12.VK_IMAGE_ASPECT_DEPTH_BIT : aspects;
    }
}
