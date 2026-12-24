package com.lowdragmc.photon.core.mixins;

import com.lowdragmc.photon.client.render.PhotonFrameSeams;
import com.lowdragmc.photon.client.render.PhotonOit;
import com.lowdragmc.photon.client.render.PhotonOitComposite;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The world's frame seams ({@link PhotonFrameSeams}). With improved transparency both points are free: the head of
 * {@code executeOit} and its return, past its pass, whose composite is Photon's when its OIT draws bloom
 * ({@link PhotonOitComposite}). With classic transparency the solid and translucent draws share one pass: it is split
 * before the translucent draws, and closed after them for the after-translucent point. Iris and KilaGraph split the
 * same pass; closing a closed pass is a no-op, so the splits chain in any order.
 */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {

    @Shadow
    @Final
    private LevelTargetBundle targets;

    /** The pass Photon opened in place of the classic one it split, closed with the method. */
    @Unique
    private @Nullable RenderPass photon$translucentPass;

    @Inject(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher;prepareFrame(Lnet/minecraft/client/renderer/SubmitNodeStorage;)Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;"))
    private void photon$beginWorldPrepare(CallbackInfo ci) {
        PhotonFrameSeams.beginPrepare(PhotonFrameSeams.world());
    }

    @Inject(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher;prepareFrame(Lnet/minecraft/client/renderer/SubmitNodeStorage;)Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;",
            shift = At.Shift.AFTER))
    private void photon$endWorldPrepare(CallbackInfo ci) {
        PhotonFrameSeams.endPrepare(PhotonFrameSeams.world());
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void photon$endWorldFrame(CallbackInfo ci) {
        PhotonFrameSeams.endView(PhotonFrameSeams.world());
    }

    @Inject(method = "executeOit", at = @At("HEAD"))
    private void photon$afterOpaqueOit(CallbackInfo ci) {
        PhotonOit.beginView();
        PhotonFrameSeams.afterOpaque(PhotonFrameSeams.world());
    }

    @ModifyExpressionValue(method = "executeOit", at = @At(value = "INVOKE",
            target = "Lcom/mojang/renderpearl/api/commands/RenderPassDescriptor$Builder;build()Lcom/mojang/renderpearl/api/commands/RenderPassDescriptor;"))
    private RenderPassDescriptor photon$openOit(RenderPassDescriptor descriptor) {
        return PhotonOitComposite.open(PhotonFrameSeams.world(), descriptor);
    }

    @WrapWithCondition(method = "executeOit", at = @At(value = "INVOKE",
            target = "Lcom/mojang/renderpearl/api/commands/RenderPass;draw(IIII)V"),
            slice = @Slice(from = @At(value = "FIELD",
                    target = "Lnet/minecraft/client/renderer/pipeline/RenderPipelines;OIT_COMPOSITE:Lcom/mojang/blaze3d/pipeline/RenderPipeline;")))
    private boolean photon$compositeOit(RenderPass pass, int vertexCount, int instanceCount, int firstVertex,
                                        int firstInstance) {
        return !PhotonOitComposite.takesOver();
    }

    @Inject(method = "executeOit", at = @At("RETURN"))
    private void photon$afterTranslucentOit(CallbackInfo ci) {
        PhotonOitComposite.finish();
        PhotonFrameSeams.afterTranslucent(PhotonFrameSeams.world());
    }

    @ModifyVariable(method = "executeClassicTransparency", at = @At("HEAD"), argsOnly = true)
    private RenderPass photon$splitAfterOpaque(RenderPass renderPass) {
        var main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
        var world = PhotonFrameSeams.world();
        // as addMainPass binds it: the translucent terrain left to draw reads it
        world.setPassBindings(next -> next.setUniform("WaterMaskSampler", targets.waterMask.get().getColorTextureView(),
                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST)));
        var pass = PhotonFrameSeams.splitAfterOpaque(world, renderPass,
                main.getColorTextureView(), main.getDepthTextureView(), "Main (after Photon's opaque FX)");
        if (pass != renderPass) {
            photon$translucentPass = pass;
        }
        return pass;
    }

    /** Around the call, as Iris wraps it: every injector into the method has drawn by the time it returns. */
    @WrapOperation(method = "lambda$addMainPass$0", require = 1, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/LevelRenderer;executeClassicTransparency(Lnet/minecraft/client/renderer/chunk/ChunkSectionsToRender;Lnet/minecraft/client/renderer/chunk/ChunkSectionsToRender$ImprovedFogTextures;Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;Lcom/mojang/renderpearl/api/commands/RenderPass;Z)V"))
    private void photon$afterTranslucentClassic(LevelRenderer self, ChunkSectionsToRender chunkSectionsToRender,
                                                ChunkSectionsToRender.@Nullable ImprovedFogTextures improvedFogTextures,
                                                FeatureRenderDispatcher.PreparedFrame featureFrame,
                                                RenderPass renderPass, boolean hasWaterMask, Operation<Void> original) {
        original.call(self, chunkSectionsToRender, improvedFogTextures, featureFrame, renderPass, hasWaterMask);
        var own = photon$translucentPass;
        photon$translucentPass = null;
        var world = PhotonFrameSeams.world();
        if (PhotonFrameSeams.wantsAfterTranslucent(world)) {
            // nothing draws into the main pass after the method
            renderPass.close();
            if (own != null) own.close();
            PhotonFrameSeams.afterTranslucent(world);
        } else if (own != null) {
            own.close();
        }
    }
}
