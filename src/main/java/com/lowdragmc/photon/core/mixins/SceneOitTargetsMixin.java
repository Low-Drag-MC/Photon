package com.lowdragmc.photon.core.mixins;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.lowdragmc.lowdraglib2.client.scene.SceneOitTargets;
import com.lowdragmc.photon.client.render.PhotonFrameSeams;
import com.lowdragmc.photon.client.render.PhotonOitComposite;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** An LDLib2 scene's OIT pass, as {@link LevelRendererMixin} does the world's: its composite may be Photon's. */
@Mixin(SceneOitTargets.class)
public abstract class SceneOitTargetsMixin {

    @ModifyExpressionValue(method = "openPass", at = @At(value = "INVOKE",
            target = "Lcom/mojang/renderpearl/api/commands/RenderPassDescriptor$Builder;build()Lcom/mojang/renderpearl/api/commands/RenderPassDescriptor;"))
    private RenderPassDescriptor photon$openOit(RenderPassDescriptor descriptor) {
        var scene = PhotonFrameSeams.currentScene();
        return scene == null ? descriptor : PhotonOitComposite.open(scene, descriptor);
    }

    @WrapMethod(method = "composite")
    private void photon$composite(RenderPass pass, Operation<Void> original) {
        if (!PhotonOitComposite.takesOver()) {
            original.call(pass);
        }
    }
}
