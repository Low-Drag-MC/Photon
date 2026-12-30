package com.lowdragmc.photon.core.mixins;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.lowdragmc.photon.client.ShaderBuild;
import com.mojang.blaze3d.shaders.Program;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Program.class)
public abstract class ProgramMixin {
    /** Asking whether it compiled waits until it has: that is for {@link ShaderBuild#take}. */
    @WrapOperation(method = "compileShaderInternal", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/GlStateManager;glGetShaderi(II)I"))
    private static int photon$askLater(int shader, int what, Operation<Integer> original) {
        return ShaderBuild.isBeginning() ? 1 : original.call(shader, what);
    }
}
