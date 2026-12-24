package com.lowdragmc.photon.client.render.portal;

import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.render.PhotonDepthCopy;
import com.lowdragmc.photon.client.render.PhotonFullscreenPass;
import com.lowdragmc.photon.client.render.PhotonPassLayouts;
import com.lowdragmc.photon.client.render.PhotonPipelines;
import com.lowdragmc.photon.client.render.PhotonSceneCapture;
import com.lowdragmc.photon.client.render.PhotonUploads;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.StencilTest;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import org.joml.Vector4f;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * The portals' attachments and the fullscreen steps between their draws. A portal phase draws over a depth-stencil of
 * its own that starts as a copy of the depth its pass tests against — the scene depth itself is never written — with
 * an empty stencil; masks draw into a coverage target, which a step turns into a group's stencil id; another sinks the
 * depth inside every open portal to the far plane (0 under reverse-Z). The attachments are kept per size, as the world
 * and an editor scene may both draw portals in a frame, and freed once none has used them for a while.
 * <p>
 * The steps draw into the depth-stencil alone. The id a step writes is the stencil reference of its pipeline, one per
 * id ({@link PortalPass#plan} hands ids out from 1, so a pass usually has one). Render thread.
 */
public final class PortalStencil {
    /**
     * 0 is "no portal": a pass opens at most this many groups. A stencil reference is a signed byte, and GL clamps a
     * negative one to 0.
     */
    public static final int MAX_GROUPS = Byte.MAX_VALUE;
    /** What masks draw their coverage into: the most alpha drawn anywhere, compared against the cutoff. */
    public static final GpuFormat COVERAGE_FORMAT = GpuFormat.RGBA8_UNORM;
    /** The phase's depth-stencil. */
    public static final GpuFormat DEPTH_FORMAT = GpuFormat.D32_FLOAT_S8_UINT;
    /** Frames a size's attachments may go unused before they are freed. */
    public static final int IDLE_FRAMES = 600;
    /** Drawn over with the pass's depth, and sampled into the interior. */
    private static final int DEPTH_USAGE = GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING;
    private static final int COVERAGE_USAGE = GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING
            | GpuTexture.USAGE_COPY_DST;

    private static final Map<Long, Attachments> BY_SIZE = new HashMap<>();
    /** The attachments of the phase running, or of the last one. */
    @Nullable
    private static Attachments current;
    /** The size the attachments last failed to be made at: said once, not every frame. */
    private static long failedSize = -1;

    private record StepKey(Step step, int reference) {
    }

    private enum Step {COPY, OPEN, SINK}

    private static final Map<StepKey, RenderPipeline> STEPS = new HashMap<>();

    private PortalStencil() {
    }

    /** std140 {@code PortalParams}: the cutoff in x — MIRRORED IN portal.fsh. Before any pass opens. */
    static GpuBufferSlice params(float cutoff) {
        return PhotonUploads.block(16, std140 -> std140.putVec4(cutoff, 0, 0, 0));
    }

    /**
     * Start a portal phase: the depth-stencil becomes a copy of {@code seedDepth} (the pass's depth, sampleable) with an
     * empty stencil. False when the attachments could not be made or the seed did not draw:
     * nothing of a portal draws then, as in 1.21.
     */
    static boolean begin(GpuTextureView seedDepth) {
        RenderSystem.assertOnRenderThread();
        var attachments = attachments(seedDepth.getWidth(0), seedDepth.getHeight(0));
        if (attachments == null) return false;
        current = attachments;
        attachments.idleFrames = 0;
        // one step seeds the depth and empties the stencil: it writes every texel, depth ALWAYS and stencil REPLACE 0
        attachments.interiorDirty = true;
        return PhotonFullscreenPass.draw("Photon portal depth", step(Step.COPY, 0), null, attachments.depthView, null,
                pass -> pass.setUniform("DiffuseSampler", seedDepth, PhotonSceneCapture.sampler()));
    }

    /** What the portal phase draws against: depth-tests and writes depth here, and the stencil holds the open portals. */
    static GpuTextureView depth() {
        return running().depthView;
    }

    /** The masks of a group draw next, into this cleared target over {@link #depth}. */
    static GpuTextureView beginCoverage() {
        var attachments = running();
        RenderSystem.getDevice().createCommandEncoder().clearColorTexture(attachments.coverage,
                new Vector4f(0, 0, 0, 0));
        return attachments.coverageView;
    }

    /** Open portal {@code id} where the masks just drawn covered more than the cutoff {@code params} carries. */
    static void open(int id, GpuBufferSlice params) {
        var attachments = running();
        PhotonFullscreenPass.draw("Photon portal open", step(Step.OPEN, id), null, attachments.depthView, null,
                pass -> {
                    pass.setUniform("DiffuseSampler", attachments.coverageView, PhotonSceneCapture.sampler());
                    pass.setUniform("PortalParams", params);
                });
    }

    /** Inside every open portal the depth goes to the far plane, so what lies behind its masks can show. */
    static void sink() {
        var attachments = running();
        PhotonFullscreenPass.draw("Photon portal sink", step(Step.SINK, 0), null, attachments.depthView, null,
                pass -> {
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
    static GpuTextureView interior() {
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

    /** Sizes holding attachments, for the uitests. */
    public static int heldSizes() {
        return BY_SIZE.size();
    }

    /** Compiles the steps of a frame with portals ahead of its first one: group id 1. */
    public static void preload() {
        PhotonPipelines.compile(step(Step.COPY, 0), PhotonPassLayouts.PORTAL_DEPTH);
        PhotonPipelines.compile(step(Step.OPEN, 1), PhotonPassLayouts.PORTAL_DEPTH);
        PhotonPipelines.compile(step(Step.SINK, 0), PhotonPassLayouts.PORTAL_DEPTH);
        PhotonDepthCopy.preload();
    }

    private static RenderPipeline step(Step step, int reference) {
        return STEPS.computeIfAbsent(new StepKey(step, reference), PortalStencil::build);
    }

    private static RenderPipeline build(StepKey key) {
        var name = key.step().name().toLowerCase(Locale.ROOT);
        var builder = PhotonFullscreenPass.builder(Photon.id("core/portal"))
                .withLocation(Photon.id("pipeline/portal_" + name
                        + (key.step() == Step.OPEN ? "_" + key.reference() : "")))
                .withShaderDefine("PORTAL_" + key.step().name());
        switch (key.step()) {
            case COPY -> builder
                    .withBindGroupLayout(BindGroupLayout.builder()
                            .withUniform("DiffuseSampler", UniformType.COMBINED_IMAGE_SAMPLER).build())
                    .withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS, true,
                            stencil(StencilTest.Op.REPLACE, CompareOp.ALWAYS_PASS, 0)));
            // depth neither tested nor written; the stencil takes the id where the shader keeps a fragment
            case OPEN -> builder
                    .withBindGroupLayout(BindGroupLayout.builder()
                            .withUniform("DiffuseSampler", UniformType.COMBINED_IMAGE_SAMPLER)
                            .withUniform("PortalParams", UniformType.UNIFORM_BUFFER)
                            .build())
                    .withDepthStencilState(new DepthStencilState(
                            stencil(StencilTest.Op.REPLACE, CompareOp.ALWAYS_PASS, key.reference())));
            case SINK -> builder
                    .withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS, true,
                            stencil(StencilTest.Op.KEEP, CompareOp.NOT_EQUAL, 0)));
        }
        return builder.build();
    }

    /** {@code pass}: what becomes of the stencil where a fragment passes. */
    private static StencilTest stencil(StencilTest.Op pass, CompareOp compare, int reference) {
        var face = new StencilTest.PerFace(StencilTest.Op.KEEP, pass, StencilTest.Op.KEEP, compare, (byte) 0xFF,
                (byte) 0xFF, (byte) reference);
        return new StencilTest(face, face);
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
                depth = device.createTexture(() -> "Photon portal depth", DEPTH_USAGE, DEPTH_FORMAT,
                        width, height, 1, 1);
                depthView = device.createTextureView(depth);
                coverage = device.createTexture(() -> "Photon portal coverage", COVERAGE_USAGE, COVERAGE_FORMAT,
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
                interior = device.createTexture(() -> "Photon portal interior depth", PhotonDepthCopy.USAGE,
                        PhotonDepthCopy.format(depth), width, height, 1, 1);
                interiorView = device.createTextureView(interior);
                interiorDirty = true;
            }
            if (interiorDirty) {
                PhotonDepthCopy.copy("Photon portal interior depth", depthView, interiorView);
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
