package com.lowdragmc.photon.client.render.portal;

import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.render.PhotonFullscreenPass;
import com.lowdragmc.photon.client.render.PhotonSceneCapture;
import com.lowdragmc.photon.client.render.pass.PassForm;
import com.lowdragmc.photon.client.render.pass.StencilReference;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import net.neoforged.neoforge.client.stencil.StencilOperation;
import net.neoforged.neoforge.client.stencil.StencilPerFaceTest;
import net.neoforged.neoforge.client.stencil.StencilTest;
import org.lwjgl.system.MemoryStack;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;

/**
 * The portals' attachments and the fullscreen steps between their draws. A portal phase draws over a depth-stencil of
 * its own that starts as a copy of the depth its pass tests against — the scene depth itself is never written — with
 * an empty stencil; masks draw into a coverage target, which a step turns into a group's stencil id; another sinks the
 * depth inside every open portal to the far plane. The attachments are kept per size, as the world and an editor scene
 * may both draw portals in a frame, and freed once none has used them for a while. The state is the steps' pipelines',
 * the id the pass's {@link StencilReference}, so a step is one pipeline for every group. Render thread.
 */
public final class PortalStencil {
    /** The stencil has 8 bits and 0 is "no portal": a frame opens at most this many groups. */
    public static final int MAX_GROUPS = PassForm.STENCIL_MASK;
    /** Frames a size's attachments may go unused before they are freed. */
    private static final int IDLE_FRAMES = 600;
    /** std140 {@code PortalParams}: vec4, the cutoff in x — MIRRORED IN portal.fsh. */
    private static final int PARAMS_SIZE = 16;
    private static final int STENCIL_MASK = PassForm.STENCIL_MASK;
    /** Copied from the pass's depth by a draw, copied into {@link #interior}. */
    private static final int DEPTH_USAGE = GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_COPY_SRC;
    private static final int INTERIOR_USAGE = GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST;
    private static final int COVERAGE_USAGE = GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING;

    private static final Map<Long, Attachments> BY_SIZE = new HashMap<>();
    /** The attachments of the phase running, or of the last one. */
    @Nullable
    private static Attachments current;
    @Nullable
    private static GpuBuffer params;
    /** The size the attachments last failed to be made at: said once, not every frame. */
    private static long failedSize = -1;

    @Nullable
    private static RenderPipeline copy, open, sink;

    private PortalStencil() {
    }

    /**
     * Start a portal phase over {@code color}: the depth-stencil becomes a copy of {@code seedDepth} (the pass's depth,
     * sampleable) with an empty stencil. False when the attachments could not be made: nothing of a portal draws then,
     * as in 1.21.
     */
    static boolean begin(GpuTextureView color, GpuTextureView seedDepth) {
        RenderSystem.assertOnRenderThread();
        var attachments = attachments(color.getWidth(0), color.getHeight(0));
        if (attachments == null) return false;
        current = attachments;
        attachments.idleFrames = 0;
        // one step seeds the depth and empties the stencil: it writes every texel, depth ALWAYS and stencil REPLACE 0
        PhotonFullscreenPass.draw("Photon portal depth", copyPipeline(), color, attachments.depthView,
                pass -> pass.bindTexture("DiffuseSampler", seedDepth, PhotonSceneCapture.sampler()));
        attachments.interiorDirty = true;
        return true;
    }

    /** What the portal phase draws against: depth-tests and writes depth here, and the stencil holds the open portals. */
    static GpuTextureView depth() {
        return running().depthView;
    }

    /** The masks of a group draw next, into this cleared target over {@link #depth}. */
    static GpuTextureView beginCoverage() {
        var coverage = running().coverageView;
        //noinspection EmptyTryBlock
        try (var ignored = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                () -> "Photon portal coverage clear", coverage, OptionalInt.of(0), null, OptionalDouble.empty())) {
        }
        return coverage;
    }

    /** Open portal {@code id} where the masks just drawn covered more than {@code cutoff}. */
    static void open(GpuTextureView color, int id, float cutoff) {
        var attachments = running();
        var block = writeParams(cutoff); // before the pass: uploads are illegal in one
        try (var ignored = StencilReference.set(id)) {
            PhotonFullscreenPass.draw("Photon portal open", openPipeline(), color, attachments.depthView, pass -> {
                pass.bindTexture("DiffuseSampler", attachments.coverageView, PhotonSceneCapture.sampler());
                pass.setUniform("PortalParams", block);
            });
        }
    }

    /** Inside every open portal the depth goes to the far plane, so what lies behind its masks can show. */
    static void sink(GpuTextureView color) {
        var attachments = running();
        PhotonFullscreenPass.draw("Photon portal sink", sinkPipeline(), color, attachments.depthView, pass -> {
        });
        attachments.interiorDirty = true;
    }

    /** A portal draw went into {@link #depth}, and may have written it. */
    static void markDirty() {
        running().interiorDirty = true;
    }

    /**
     * The portal depth as it stands, for the scene-depth samplers of what draws through or around a portal: a soft
     * particle inside one fades against the sunk depth, not against the wall it opens. Before a pass opens.
     */
    public static GpuTextureView interior() {
        return running().interior();
    }

    /** Frame boundary: a size no phase has used for a while gives its attachments back. */
    public static void endFrame() {
        BY_SIZE.values().removeIf(attachments -> {
            if (++attachments.idleFrames <= IDLE_FRAMES) return false;
            if (attachments == current) current = null;
            attachments.close();
            return true;
        });
    }

    /** Compiles the fullscreen steps of a frame with portals, ahead of its first one: one of each for every group. */
    public static void preload() {
        var device = RenderSystem.getDevice();
        device.precompilePipeline(copyPipeline());
        device.precompilePipeline(openPipeline());
        device.precompilePipeline(sinkPipeline());
    }

    private static RenderPipeline.Builder step(String name, String define) {
        return PhotonFullscreenPass.builder(Photon.id("core/portal"))
                .withLocation(Photon.id("pipeline/portal_" + name))
                .withShaderDefine(define)
                .withColorTargetState(new ColorTargetState(Optional.empty(), ColorTargetState.WRITE_NONE));
    }

    private static RenderPipeline copyPipeline() {
        if (copy == null) {
            copy = step("copy", "PORTAL_COPY")
                    .withSampler("DiffuseSampler")
                    .withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS, true))
                    .withStencilTest(new StencilTest(new StencilPerFaceTest(StencilOperation.KEEP,
                            StencilOperation.KEEP, StencilOperation.REPLACE, CompareOp.ALWAYS_PASS),
                            STENCIL_MASK, STENCIL_MASK, 0))
                    .build();
        }
        return copy;
    }

    /** No depth state: depth is neither tested nor written, and the stencil test still runs. Writes the pass's id. */
    private static RenderPipeline openPipeline() {
        if (open == null) {
            open = step("open", "PORTAL_OPEN")
                    .withSampler("DiffuseSampler")
                    .withUniform("PortalParams", UniformType.UNIFORM_BUFFER)
                    .withStencilTest(new StencilTest(new StencilPerFaceTest(StencilOperation.KEEP,
                            StencilOperation.KEEP, StencilOperation.REPLACE, CompareOp.ALWAYS_PASS),
                            STENCIL_MASK, STENCIL_MASK, StencilReference.DYNAMIC))
                    .build();
        }
        return open;
    }

    private static RenderPipeline sinkPipeline() {
        if (sink == null) {
            sink = step("sink", "PORTAL_SINK")
                    .withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS, true))
                    .withStencilTest(new StencilTest(new StencilPerFaceTest(StencilOperation.KEEP,
                            StencilOperation.KEEP, StencilOperation.KEEP, CompareOp.NOT_EQUAL),
                            STENCIL_MASK, STENCIL_MASK, 0))
                    .build();
        }
        return sink;
    }

    private static GpuBufferSlice writeParams(float cutoff) {
        if (params == null) {
            params = RenderSystem.getDevice().createBuffer(() -> "PhotonPortalParams",
                    GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, PARAMS_SIZE);
        }
        // one buffer rewritten per open: an update is ordered after the draws before it
        var block = params.slice(0, PARAMS_SIZE);
        try (var stack = MemoryStack.stackPush()) {
            var bytes = stack.calloc(PARAMS_SIZE);
            bytes.putFloat(0, cutoff);
            RenderSystem.getDevice().createCommandEncoder().writeToBuffer(block, bytes);
        }
        return block;
    }

    private static Attachments running() {
        return Objects.requireNonNull(current, "no portal phase has begun");
    }

    @Nullable
    private static Attachments attachments(int width, int height) {
        var size = (long) width << 32 | height;
        var attachments = BY_SIZE.get(size);
        if (attachments != null) return attachments;
        try {
            attachments = new Attachments(width, height);
        } catch (RuntimeException e) {
            if (failedSize != size) {
                Photon.LOGGER.error("Photon portals: could not make their {}x{} buffers", width, height, e);
            }
            failedSize = size;
            return null;
        }
        BY_SIZE.put(size, attachments);
        return attachments;
    }

    private static final class Attachments implements AutoCloseable {
        final int width, height;
        final GpuTexture depth, coverage;
        final GpuTextureView depthView, coverageView;
        @Nullable
        GpuTexture interior;
        @Nullable
        GpuTextureView interiorView;
        boolean interiorDirty;
        int idleFrames;

        Attachments(int width, int height) {
            this.width = width;
            this.height = height;
            var device = RenderSystem.getDevice();
            GpuTexture depth = null, coverage = null;
            GpuTextureView depthView = null;
            try {
                depth = device.createTexture(() -> "Photon portal depth", DEPTH_USAGE, TextureFormat.DEPTH32_STENCIL8,
                        width, height, 1, 1);
                depthView = device.createTextureView(depth);
                coverage = device.createTexture(() -> "Photon portal coverage", COVERAGE_USAGE, TextureFormat.RGBA8,
                        width, height, 1, 1);
                coverageView = device.createTextureView(coverage);
            } catch (RuntimeException e) {
                closeAll(depthView, depth, coverage);
                throw e;
            }
            this.depth = depth;
            this.depthView = depthView;
            this.coverage = coverage;
        }

        GpuTextureView interior() {
            if (interior == null || interiorView == null) {
                var device = RenderSystem.getDevice();
                interior = device.createTexture(() -> "Photon portal interior depth", INTERIOR_USAGE,
                        TextureFormat.DEPTH32_STENCIL8, width, height, 1, 1);
                interiorView = device.createTextureView(interior);
                interiorDirty = true;
            }
            if (interiorDirty) {
                RenderSystem.getDevice().createCommandEncoder()
                        .copyTextureToTexture(depth, interior, 0, 0, 0, 0, 0, width, height);
                interiorDirty = false;
            }
            return interiorView;
        }

        @Override
        public void close() {
            closeAll(depthView, coverageView, interiorView, depth, coverage, interior);
        }

        private static void closeAll(@Nullable AutoCloseable... resources) {
            for (var resource : resources) {
                if (resource == null) continue;
                try {
                    resource.close();
                } catch (Exception e) {
                    Photon.LOGGER.warn("Photon portals: could not free an attachment", e);
                }
            }
        }
    }
}
