package com.lowdragmc.photon.client.render;

import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.PhotonParticleManager;
import com.lowdragmc.photon.client.compat.iris.IrisCompat;
import com.lowdragmc.photon.client.compat.iris.IrisCompositeMode;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendEquation;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.BlendFactor;
import com.mojang.renderpearl.api.pipeline.BlendOp;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.systems.ScissorState;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import org.joml.Vector4f;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Distortions that add up: each adds its push into a frame-sized RGBA16F sum, and the frame is bent once by the total,
 * so hazes in front of each other bend together. rg is the push in screen uv, b how far the tints darken, a the nearest
 * one's {@code 1 / (1 + eye)}, kept by a MAX on alpha ({@link #STACK_BLEND}). A distortion with a colour fringe also
 * adds its fringe into a second sum, by drawing again as its pipeline's fringe twin ({@link #fringeOf}): 1.21 wrote
 * both from one draw, and a pass here has one colour target. {@link #INLINE} is bent at the end of
 * each in-place drain, {@link #LAYER} once the deferred layer is merged. Under a shader pack only for
 * {@link IrisCompositeMode#AFTER_PACK}: every other mode merges the FX into the pack's own targets mid-frame, and the
 * frame is the pack's.
 */
public final class StackedDistortion {
    /** Colour adds up; alpha keeps the nearest, the larger {@code 1 / (1 + eye)}. */
    public static final BlendFunction STACK_BLEND = new BlendFunction(
            new BlendEquation(BlendFactor.ONE, BlendFactor.ONE, BlendOp.ADD),
            new BlendEquation(BlendFactor.ONE, BlendFactor.ONE, BlendOp.MAX));
    private static final int USAGE = GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT
            | GpuTexture.USAGE_COPY_DST;
    /** Frames a size's buffers may go unused before they are freed. */
    private static final int IDLE_FRAMES = 120;
    /** The stacked variants of the materials' pipelines — the drain draws exactly these into the offsets. */
    private static final Set<RenderPipeline> STACKED = ConcurrentHashMap.newKeySet();
    /** A fringing stacked pipeline's twin that adds its fringe instead of its push (KILA_SCREEN_STACK_FRINGE). */
    private static final Map<RenderPipeline, RenderPipeline> FRINGES = new ConcurrentHashMap<>();
    /** The bend, per format of the frame it bends (the in-place draw target, or the output a layer merged onto) and
     *  whether it splits the channels by a fringe sum. */
    private static final Map<BendKey, RenderPipeline> BENDS = new ConcurrentHashMap<>();

    private record BendKey(GpuFormat format, boolean fringe) {
    }

    public static final Accumulator INLINE = new Accumulator("Photon stacked distortion");
    public static final Accumulator LAYER = new Accumulator("Photon stacked distortion (layer)");

    private static int frame;

    private StackedDistortion() {
    }

    /**
     * Whether a distortion drawing now can stack: in a frame Photon owns — an editor scene is one under a shader pack
     * too — or one the pack finishes before Photon's layer is merged onto it ({@link IrisCompositeMode#AFTER_PACK}),
     * which is when {@link #LAYER} bends the finished frame.
     */
    public static boolean available() {
        if (RenderSystem.tryGetDevice() == null) return false;
        if (!IrisCompat.isUsingShaderPack() || PhotonParticleManager.isEditorSceneRendering()) return true;
        return IrisCompat.compositeMode() == IrisCompositeMode.AFTER_PACK;
    }

    /** Compile the bends of the formats a frame comes in ahead of the first stacked draw. */
    public static void preload() {
        var output = Minecraft.getInstance().gameRenderer.mainRenderTarget().getColorTexture().getFormat();
        for (var fringe : new boolean[]{false, true}) {
            PhotonPipelines.compile(bendPipeline(PhotonPipelines.HDR_FORMAT, fringe));
            PhotonPipelines.compile(bendPipeline(output, fringe));
        }
    }

    public static RenderPipeline mark(RenderPipeline pipeline) {
        return mark(pipeline, null);
    }

    /** {@code fringe}: the twin a fringing distortion draws its fringe with, released with {@code pipeline}. */
    public static RenderPipeline mark(RenderPipeline pipeline, @Nullable RenderPipeline fringe) {
        STACKED.add(pipeline);
        if (fringe != null) FRINGES.put(pipeline, fringe);
        return pipeline;
    }

    /** The fringe twin of a stacked pipeline, null when it fringes nothing. */
    @Nullable
    public static RenderPipeline fringeOf(RenderPipeline pipeline) {
        return FRINGES.get(pipeline);
    }

    /** See {@link PhotonPipelines#release}: the fringe twin goes with its pipeline. */
    static void unmark(RenderPipeline pipeline) {
        STACKED.remove(pipeline);
        var fringe = FRINGES.remove(pipeline);
        if (fringe != null) PhotonPipelines.release(fringe);
    }

    public static boolean isStacked(RenderPipeline pipeline) {
        return STACKED.contains(pipeline);
    }

    /** Frame boundary: offsets a frame never bent must not land on the next one; long-unused buffers are freed. */
    public static void endFrame() {
        frame++;
        INLINE.endFrame();
        LAYER.endFrame();
    }

    /** {@code fringe}: the bend that also splits the channels by the fringe sum (KILA_STACK_FRINGE). */
    private static RenderPipeline bendPipeline(GpuFormat format, boolean fringe) {
        return BENDS.computeIfAbsent(new BendKey(format, fringe), key -> {
            var layout = BindGroupLayout.builder()
                    .withUniform("DiffuseSampler", UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("OffsetSampler", UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("DepthSampler", UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform(PhotonEngineUniforms.UBO_NAME, UniformType.UNIFORM_BUFFER);
            var builder = PhotonFullscreenPass.builder(Photon.id("core/kila_stack"))
                    .withLocation(Photon.id("pipeline/kila_stack_" + key.format().name().toLowerCase(Locale.ROOT)
                            + (key.fringe() ? "_fringe" : "")))
                    // the frame's alpha is not ours: in the editor it is the coverage the PIP composite reads
                    .withColorTargetState(new ColorTargetState(Optional.empty(), key.format(),
                            ColorTargetState.WRITE_COLOR));
            if (key.fringe()) {
                // declared only under the define: Vulkan keeps an unread declaration, and a declared one is bound
                builder.withShaderDefine("KILA_STACK_FRINGE");
                layout.withUniform("FringeSampler", UniformType.COMBINED_IMAGE_SAMPLER);
            }
            return builder.withBindGroupLayout(layout.build()).build();
        });
    }

    /**
     * One sum of offsets and the copies its bend reads, kept per frame size: the world and an editor scene draw into
     * targets of different sizes in the same frame. Render thread only.
     */
    public static final class Accumulator {
        private final String label;
        private final Map<Long, Buffers> bySize = new HashMap<>();

        private Accumulator(String label) {
            this.label = label;
        }

        private static long size(int width, int height) {
            return ((long) width << 32) | (height & 0xFFFFFFFFL);
        }

        /**
         * What a stacked draw into a {@code width x height} frame adds into — cleared before the first one since the
         * last bend. Before the pass opens.
         */
        public GpuTextureView target(int width, int height) {
            var buffers = bySize.get(size(width, height));
            if (buffers == null) {
                // a new size is most often a resize: what neither this frame nor the last used would pile up
                bySize.values().removeIf(stale -> {
                    if (frame - stale.lastUsed <= 1) return false;
                    stale.close();
                    return true;
                });
                buffers = new Buffers(label, width, height);
                bySize.put(size(width, height), buffers);
            }
            buffers.lastUsed = frame;
            if (!buffers.pending) {
                RenderSystem.getDevice().createCommandEncoder().clearColorTexture(buffers.offsets,
                        new Vector4f(0, 0, 0, 0));
                buffers.pending = true;
            }
            return buffers.offsetsView;
        }

        /**
         * What a fringe twin's draw into a {@code width x height} frame adds into: after {@link #target} for the same
         * draw, and cleared before the first fringe since the last bend. Before the pass opens.
         */
        @Nullable
        public GpuTextureView fringeTarget(int width, int height) {
            var buffers = bySize.get(size(width, height));
            if (buffers == null || !buffers.pending) return null;
            if (buffers.fringe == null) {
                var device = RenderSystem.getDevice();
                buffers.fringe = device.createTexture(() -> label + " fringe", USAGE, PhotonPipelines.HDR_FORMAT,
                        width, height, 1, 1);
                buffers.fringeView = device.createTextureView(buffers.fringe);
            }
            buffers.fringeLastUsed = frame;
            if (!buffers.fringePending) {
                RenderSystem.getDevice().createCommandEncoder().clearColorTexture(buffers.fringe,
                        new Vector4f(0, 0, 0, 0));
                buffers.fringePending = true;
            }
            return buffers.fringeView;
        }

        /** Dev hook for the uitests: whether any size holds a fringe sum (made at its first fringe, freed idle). */
        public boolean holdsFringe() {
            for (var buffers : bySize.values()) {
                if (buffers.fringe != null) return true;
            }
            return false;
        }

        /** Dev hook for the uitests: a size's summed offsets as the last bend left them, null when none. */
        @Nullable
        public GpuTexture offsets(int width, int height) {
            var buffers = bySize.get(size(width, height));
            return buffers == null ? null : buffers.offsets;
        }

        /** Dev hook for the uitests: a size's summed fringe as the last bend left it, null when none. */
        @Nullable
        public GpuTexture fringe(int width, int height) {
            var buffers = bySize.get(size(width, height));
            return buffers == null ? null : buffers.fringe;
        }

        /**
         * Bend {@code frame} by what was summed for its size and start over; {@code depth} the frame's own, sampled
         * through a copy. Inside {@code scissor} when one is given.
         */
        public void bend(@Nullable GpuTextureView frame, @Nullable GpuTextureView depth,
                         @Nullable ScissorState scissor) {
            if (frame == null || depth == null) return;
            var buffers = bySize.get(size(frame.getWidth(0), frame.getHeight(0)));
            if (buffers == null || !buffers.pending) return;
            buffers.pending = false;
            var fringe = buffers.fringePending && buffers.fringeView != null;
            buffers.fringePending = false;
            var engine = PhotonEngineUniforms.currentSlice();
            var frameCopy = buffers.frameCopy.copyOf(frame);
            var depthCopy = buffers.depthCopy.copyOf(depth);
            if (engine == null || frameCopy == null || depthCopy == null) return;
            var linear = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
            var nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
            PhotonFullscreenPass.draw("Photon stacked distortion bend",
                    bendPipeline(frame.texture().getFormat(), fringe), frame, scissor, pass -> {
                        pass.setUniform("DiffuseSampler", frameCopy, linear);
                        pass.setUniform("OffsetSampler", buffers.offsetsView, nearest);
                        if (fringe) pass.setUniform("FringeSampler", buffers.fringeView, nearest);
                        pass.setUniform("DepthSampler", depthCopy, nearest);
                        pass.setUniform(PhotonEngineUniforms.UBO_NAME, engine);
                    });
        }

        private void endFrame() {
            bySize.values().removeIf(buffers -> {
                buffers.pending = false;
                buffers.fringePending = false;
                if (frame - buffers.lastUsed < IDLE_FRAMES) {
                    // the fringe goes on its own once nothing fringes, while stacking without one goes on
                    if (frame - buffers.fringeLastUsed >= IDLE_FRAMES) buffers.closeFringe();
                    return false;
                }
                buffers.close();
                return true;
            });
        }
    }

    /** One size's offsets, and the frame and depth copies a bend samples. */
    private static final class Buffers {
        final GpuTexture offsets;
        final GpuTextureView offsetsView;
        final PhotonTextureCopy frameCopy;
        final PhotonTextureCopy depthCopy;
        /** offsets were added since the last bend */
        boolean pending;
        /** made at the first fringe: a frame of distortions that fringe nothing never needs it */
        @Nullable
        GpuTexture fringe;
        @Nullable
        GpuTextureView fringeView;
        /** fringes were added since the last bend */
        boolean fringePending;
        int lastUsed, fringeLastUsed;

        Buffers(String label, int width, int height) {
            var device = RenderSystem.getDevice();
            offsets = device.createTexture(() -> label, USAGE, PhotonPipelines.HDR_FORMAT, width, height, 1, 1);
            offsetsView = device.createTextureView(offsets);
            frameCopy = new PhotonTextureCopy(label + " frame");
            depthCopy = new PhotonTextureCopy(label + " depth");
        }

        void closeFringe() {
            if (fringeView != null) fringeView.close();
            if (fringe != null) fringe.close();
            fringeView = null;
            fringe = null;
        }

        void close() {
            closeFringe();
            offsetsView.close();
            offsets.close();
            frameCopy.close();
            depthCopy.close();
        }
    }
}
