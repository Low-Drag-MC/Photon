package com.lowdragmc.photon.client.render;

import com.lowdragmc.photon.Photon;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import org.joml.Vector4f;

import javax.annotation.Nullable;

/**
 * Pre-FX copies of the current target's colour/depth for {@code SamplerScene*} and the wireframe overlay, taken
 * on demand per stage. Needs {@code COPY_SRC} on the source; colour falls back to a sampling draw, depth has no
 * fallback. Outside a render pass only.
 */
public final class PhotonSceneCapture {

    private static final PhotonTextureCopy COLOR = new PhotonTextureCopy("Photon scene capture");
    private static final PhotonTextureCopy DEPTH = new PhotonTextureCopy("Photon scene depth capture");

    private PhotonSceneCapture() {
    }

    /** Null when the target cannot be copied. */
    @Nullable
    public static GpuTextureView captureColor(GpuTextureView target) {
        colorCaptures++;
        return COLOR.copyOf(target);
    }

    /** Null when the target cannot be copied. */
    @Nullable
    public static GpuTextureView captureDepth(GpuTextureView target) {
        depthCaptures++;
        return DEPTH.copyOf(target);
    }

    /** Depth copies taken since launch, for {@code SoftParticleScenario}. */
    public static int depthCaptures() {
        return depthCaptures;
    }

    private static int depthCaptures;
    private static int colorCaptures;

    /** Full-screen copies of either kind taken since launch — what a material reading the scene costs a frame. */
    public static int captures() {
        return colorCaptures + depthCaptures;
    }

    /** For renderers without a scene of their own (material previews). */
    @Nullable
    public static GpuTextureView lastColorView() {
        return COLOR.view();
    }

    @Nullable
    public static GpuTextureView lastDepthView() {
        return DEPTH.view();
    }

    // ---- the 26.1 depth convention, for legacy custom shaders ----------------------------------------

    private static final LegacyCopy LEGACY_SCENE = new LegacyCopy("Photon legacy scene depth");
    private static final LegacyCopy LEGACY_INTERIOR = new LegacyCopy("Photon legacy portal interior depth");
    @Nullable
    private static RenderPipeline legacyDepthPipeline;
    @Nullable
    private static GpuTexture legacyStandIn;
    @Nullable
    private static GpuTextureView legacyStandInView;

    /** {@code 1 - depth} in R32F for legacy shaders; pairs with {@code PhotonEngineUniforms.legacySlice()}. */
    public static GpuTextureView legacyDepth(GpuTextureView depthCapture) {
        return LEGACY_SCENE.convert(depthCapture);
    }

    /** {@link #legacyDepth} of a portal's interior, apart from the scene's: one stage reads both. */
    public static GpuTextureView legacyInteriorDepth(GpuTextureView interior) {
        return LEGACY_INTERIOR.convert(interior);
    }

    private static final class LegacyCopy {
        private final String label;
        @Nullable
        private GpuTexture texture;
        @Nullable
        private GpuTextureView view;

        LegacyCopy(String label) {
            this.label = label;
        }

        GpuTextureView convert(GpuTextureView depth) {
            var source = depth.texture();
            var w = source.getWidth(0);
            var h = source.getHeight(0);
            if (texture == null || view == null || texture.getWidth(0) != w || texture.getHeight(0) != h) {
                if (view != null) view.close();
                if (texture != null) texture.close();
                var device = RenderSystem.getDevice();
                texture = device.createTexture(() -> label,
                        GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT, GpuFormat.R32_FLOAT,
                        w, h, 1, 1);
                view = device.createTextureView(texture);
            }
            if (legacyDepthPipeline == null) {
                legacyDepthPipeline = PhotonFullscreenPass.builder(Photon.id("core/photon_legacy_depth"))
                        .withLocation(Photon.id("pipeline/legacy_depth"))
                        .withBindGroupLayout(BindGroupLayout.builder()
                                .withUniform("InSampler", UniformType.COMBINED_IMAGE_SAMPLER).build())
                        .withColorTargetState(PhotonFullscreenPass.opaqueTarget(GpuFormat.R32_FLOAT))
                        .build();
            }
            var nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
            PhotonFullscreenPass.draw(label, legacyDepthPipeline, view, null,
                    pass -> pass.setUniform("InSampler", depth, nearest));
            return view;
        }
    }

    /** {@link #standInDepth()} in the legacy convention (far = 1). */
    public static GpuTextureView legacyStandInDepth() {
        if (legacyStandInView == null) {
            var device = RenderSystem.getDevice();
            legacyStandIn = device.createTexture(() -> "Photon legacy scene depth stand-in",
                    GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST, GpuFormat.R32_FLOAT, 1, 1, 1, 1);
            legacyStandInView = device.createTextureView(legacyStandIn);
            device.createCommandEncoder().clearColorTexture(legacyStandIn, new Vector4f(1, 1, 1, 1));
        }
        return legacyStandInView;
    }

    // ---- stand-ins -----------------------------------------------------------------------------------

    @Nullable
    private static GpuTexture standInColor;
    @Nullable
    private static GpuTextureView standInColorView;
    @Nullable
    private static GpuTexture standInDepth;
    @Nullable
    private static GpuTextureView standInDepthView;

    /** Transparent black, bound when no capture could be taken; a declared sampler must always be bound. */
    public static GpuTextureView standInColor() {
        if (standInColorView == null) {
            var device = RenderSystem.getDevice();
            standInColor = device.createTexture(() -> "Photon scene colour stand-in",
                    GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST, GpuFormat.RGBA8_UNORM, 1, 1, 1, 1);
            standInColorView = device.createTextureView(standInColor);
            device.createCommandEncoder().clearColorTexture(standInColor, new Vector4f(0, 0, 0, 0));
        }
        return standInColorView;
    }

    /** The far plane everywhere (reverse-Z: 0). */
    public static GpuTextureView standInDepth() {
        if (standInDepthView == null) {
            var device = RenderSystem.getDevice();
            standInDepth = device.createTexture(() -> "Photon scene depth stand-in",
                    GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST, GpuFormat.D32_FLOAT, 1, 1, 1, 1);
            standInDepthView = device.createTextureView(standInDepth);
            device.createCommandEncoder().clearDepthTexture(standInDepth, RenderSystem.DEFAULT_DEPTH_CLEAR_VALUE);
        }
        return standInDepthView;
    }

    public static GpuSampler sampler() {
        return RenderSystem.getSamplerCache().getSampler(
                AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE,
                FilterMode.NEAREST, FilterMode.NEAREST, false);
    }
}
