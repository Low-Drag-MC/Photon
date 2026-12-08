package com.lowdragmc.photon.client.render;

import com.lowdragmc.photon.Photon;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import org.joml.Vector4f;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A standalone <b>premultiplied FX layer</b>: the same RGBA16F storage as {@link PhotonDrawTarget}, but
 * <i>cleared to transparent black</i> instead of seeded with the scene, and merged back with a
 * {@code ONE / ONE_MINUS_SRC_ALPHA} blend instead of a replace.
 *
 * <p>Two features need exactly this and nothing else:
 * <ul>
 *   <li>{@link FXCompositeMode#LATE} — the layer tests against the opaque-only depth and is merged after the
 *       level render, so water and glass cannot slice the FX behind them;</li>
 *   <li>a shader pack — the layer is handed to the pack's own translucent target, which is what a
 *       pack's {@code gbuffers_*_translucent} program would have written.</li>
 * </ul>
 *
 * <p>Because the destination is transparent black rather than the scene, the alpha channel stops being
 * a decorative value and becomes <b>coverage</b> — "how much of the backdrop did this layer hide". Every
 * draw into it must therefore go through {@link PremultipliedBlendPlan}; blends that read the destination
 * colour cannot be expressed here at all and are routed away by {@link PremultipliedBlendPlan#isLayerSafe}.
 *
 * <p>Bloom may run over the layer first and that is safe: every bloom pass that writes back into its
 * target declares {@code WRITE_COLOR}, so the coverage this composite reads is exactly what the FX draws
 * left. (1.21 had to carry a second, un-bloomed alpha texture for precisely this reason.)
 *
 * <p>Pooled per size and evicted when unused, exactly like {@link PhotonDrawTarget}. Render thread only.
 */
public final class PhotonFXLayer implements AutoCloseable {

    /** {@code COPY_DST} for {@code clearColorTexture}. */
    private static final int USAGE = GpuTexture.USAGE_TEXTURE_BINDING
            | GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_COPY_DST;

    private static final Map<Long, PhotonFXLayer> INSTANCES = new ConcurrentHashMap<>();
    private static long frameCounter;

    public static PhotonFXLayer acquire(int width, int height) {
        var key = ((long) width << 32) | (height & 0xFFFFFFFFL);
        var layer = INSTANCES.computeIfAbsent(key, k -> new PhotonFXLayer(Math.max(1, width), Math.max(1, height)));
        layer.lastUsedFrame = frameCounter;
        return layer;
    }

    /**
     * The layer of this size that something already drew into THIS frame, or null. A bare lookup that
     * never allocates — the merge step asks every view, including ones that never layer anything (the
     * editor scene), and {@link #acquire} would hand those a screen-sized RGBA16F for nothing.
     */
    @Nullable
    public static PhotonFXLayer inUse(int width, int height) {
        var layer = INSTANCES.get(((long) width << 32) | (height & 0xFFFFFFFFL));
        return layer != null && layer.usedThisFrame() ? layer : null;
    }

    /** Frame boundary: drop layers nothing rendered into for a while. */
    public static void endFrame() {
        frameCounter++;
        INSTANCES.values().removeIf(layer -> {
            if (frameCounter - layer.lastUsedFrame > 120) {
                layer.close();
                return true;
            }
            return false;
        });
    }

    private record CompositeKey(GpuFormat format, boolean writeAlpha) {
    }

    private static final Map<CompositeKey, RenderPipeline> COMPOSITES = new ConcurrentHashMap<>();

    /** Compile the composites onto the main target ahead of the first merge ({@code PhotonFramePasses}). */
    static void preload() {
        var format = Minecraft.getInstance().gameRenderer.mainRenderTarget().getColorTexture().getFormat();
        PhotonPipelines.compile(compositePipeline(format, true));
        PhotonPipelines.compile(compositePipeline(format, false));
    }

    /**
     * {@code dst = src + dst * (1 - src.a)}, one pipeline per destination format. Alpha is written only into a
     * translucent accumulator, whose alpha is coverage.
     */
    private static RenderPipeline compositePipeline(GpuFormat format, boolean writeAlpha) {
        return COMPOSITES.computeIfAbsent(new CompositeKey(format, writeAlpha), key ->
                PhotonFullscreenPass.builder(Photon.id("core/fx_layer_composite"))
                        .withLocation(Photon.id("pipeline/fx_layer_composite_"
                                + key.format().name().toLowerCase(Locale.ROOT) + (key.writeAlpha() ? "" : "_rgb")))
                        .withBindGroupLayout(BindGroupLayout.builder().withUniform("colorSampler", UniformType.COMBINED_IMAGE_SAMPLER).build())
                        .withColorTargetState(new ColorTargetState(
                                Optional.of(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA), key.format(),
                                key.writeAlpha() ? ColorTargetState.WRITE_ALL : ColorTargetState.WRITE_COLOR))
                        .build());
    }

    private final GpuTexture texture;
    private final GpuTextureView view;
    private long lastUsedFrame;
    private long clearedFrame = Long.MIN_VALUE;

    private PhotonFXLayer(int width, int height) {
        var device = RenderSystem.getDevice();
        this.texture = device.createTexture(() -> "Photon fx layer", USAGE, PhotonPipelines.HDR_FORMAT,
                width, height, 1, 1);
        this.view = device.createTextureView(texture);
    }

    /** What the layer's render passes use as their color attachment. */
    public GpuTextureView view() {
        return view;
    }

    /**
     * Reset to transparent black, <b>once per frame</b>. Unlike {@link PhotonDrawTarget#copyFrom} this is
     * a genuine clear — the layer must start with zero coverage, or last frame's FX would be composited
     * again.
     * <p>
     * Once per frame rather than once per drain because every Photon stage of a frame accumulates into
     * the SAME layer before it is merged: clearing again at the translucent stage would throw away
     * whatever the opaque one drew. (1.21 said the same thing as "both queues accumulate into it before
     * it is consumed".)
     *
     * @return true when this call did the clearing, i.e. this is the frame's first use of the layer
     */
    public boolean beginFrame() {
        if (clearedFrame == frameCounter) {
            return false;
        }
        clearedFrame = frameCounter;
        RenderSystem.getDevice().createCommandEncoder().clearColorTexture(texture, new Vector4f(0, 0, 0, 0));
        return true;
    }

    /** Whether anything drew into this layer during the current frame. */
    public boolean usedThisFrame() {
        return clearedFrame == frameCounter;
    }

    /**
     * Blend this layer onto {@code destination}.
     *
     * @param writeAlpha  false when the destination's alpha is not ours: MC's main target is already
     *                    opaque, and a pack's scene colour owns that channel. True when the destination
     *                    is a translucent accumulator, whose alpha the pack reads back as coverage.
     */
    public void compositeTo(GpuTextureView destination, boolean writeAlpha) {
        var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        PhotonFullscreenPass.draw("Photon fx layer composite", compositePipeline(destination.texture().getFormat(), writeAlpha), destination,
                pass -> pass.setUniform("colorSampler", view, sampler));
    }

    @Override
    public void close() {
        view.close();
        texture.close();
    }
}
