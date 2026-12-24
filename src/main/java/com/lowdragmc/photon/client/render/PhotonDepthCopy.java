package com.lowdragmc.photon.client.render;

import com.lowdragmc.photon.Photon;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;

/**
 * A target's depth into a texture of Photon's own, to sample or to draw against; never its stencil. A depth-only source
 * is copied as a texture. One with a stencil, as a portal's, is drawn into a depth-only one instead: nobody reads the
 * stencil, and 26.4's GL {@code copyTextureToTexture} attaches such a texture at the wrong mip level. Render thread,
 * outside any pass.
 */
public final class PhotonDepthCopy {

    /** What the texture a copy goes into needs at least. */
    public static final int USAGE = GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST
            | GpuTexture.USAGE_RENDER_ATTACHMENT;

    private static final RenderPipeline DRAW = PhotonFullscreenPass.builder(Photon.id("core/photon_copy"))
            .withLocation(Photon.id("pipeline/copy_depth"))
            .withShaderDefine("COPY_DEPTH")
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("InSampler", UniformType.COMBINED_IMAGE_SAMPLER).build())
            .withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS, true))
            .build();

    private PhotonDepthCopy() {
    }

    /** The format a copy of {@code source} has. */
    public static GpuFormat format(GpuTexture source) {
        return source.getFormat().hasStencilAspect() ? GpuFormat.D32_FLOAT : source.getFormat();
    }

    public static boolean canCopy(GpuTexture source) {
        return copiesDirectly(source) || (source.usage() & GpuTexture.USAGE_TEXTURE_BINDING) != 0;
    }

    /**
     * {@code source}'s depth into {@code destination}: the same size, in the format {@link #format} names, with
     * {@link #USAGE}. False when the source can be neither copied nor sampled.
     */
    public static boolean copy(String label, GpuTextureView source, GpuTextureView destination) {
        var from = source.texture();
        if (copiesDirectly(from)) {
            RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(from, destination.texture(),
                    0, 0, 0, 0, 0, from.getWidth(0), from.getHeight(0));
            return true;
        }
        return canCopy(from) && PhotonFullscreenPass.draw(label, DRAW, null, destination, null,
                pass -> pass.setUniform("InSampler", source, PhotonSceneCapture.sampler()));
    }

    private static boolean copiesDirectly(GpuTexture source) {
        return !source.getFormat().hasStencilAspect() && (source.usage() & GpuTexture.USAGE_COPY_SRC) != 0;
    }

    /** Compiles the drawn copy ahead of a frame that needs it. */
    public static void preload() {
        PhotonPipelines.compile(DRAW, PhotonPassLayouts.of(null, GpuFormat.D32_FLOAT));
    }
}
