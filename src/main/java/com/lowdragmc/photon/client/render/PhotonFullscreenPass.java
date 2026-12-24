package com.lowdragmc.photon.client.render;

import com.lowdragmc.photon.Photon;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.resources.Identifier;
import org.lwjgl.system.MemoryUtil;

import javax.annotation.Nullable;
import java.util.function.Consumer;

/**
 * The fullscreen draw behind bloom, post effects and format-converting copies: one NDC-covering triangle, with
 * {@code texCoord = Position.xy * 0.5 + 0.5} as compiled fullscreen graphs expect. Each draw opens its own pass, so it
 * runs only where no pass is open — {@code RenderFrameEvent.Pre}, Photon's frame seams, {@code AfterLevel}.
 */
public final class PhotonFullscreenPass {

    /** The shared vertex stage; pass pipelines pair it with their own fragment shader. */
    public static final String VERTEX_SHADER_PATH = "core/fullscreen";

    @Nullable
    private static GpuBuffer triangle;

    private PhotonFullscreenPass() {
    }

    /** No shader stages and no depth state (Vulkan needs a depth attachment for one). */
    public static RenderPipeline.Builder builder() {
        return RenderPipeline.builder()
                .withVertexBinding(0, DefaultVertexFormat.POSITION)
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                .withCull(false);
    }

    /** A pipeline builder over the fullscreen triangle — samplers and state are the caller's. */
    public static RenderPipeline.Builder builder(Identifier fragmentShader) {
        return builder()
                .withVertexShader(Photon.id(VERTEX_SHADER_PATH))
                .withFragmentShader(fragmentShader);
    }

    /**
     * {@code bind} must bind everything the pipeline declares; no default uniforms are bound. False when nothing was
     * drawn — the pipeline does not compile — so a caller handing the target on knows it holds stale contents.
     */
    public static boolean draw(String label, RenderPipeline pipeline, GpuTextureView target,
                               Consumer<RenderPass> bind) {
        return draw(label, pipeline, target, null, null, bind);
    }

    /**
     * Into a colour target, a depth(-stencil) one, or both; at least one is given. A pipeline whose state tests or
     * writes depth needs the depth one. Opens its own pass, so no pass may be open; {@code area} is what of the targets
     * it draws, null for all of them. A pipeline that does not compile is skipped (and reported where it failed).
     */
    public static boolean draw(String label, RenderPipeline pipeline, @Nullable GpuTextureView target,
                               @Nullable GpuTextureView depth, @Nullable RenderPass.RenderArea area,
                               Consumer<RenderPass> bind) {
        // allocated before the pass opens
        var geometry = triangle();
        var layout = PhotonPassLayouts.of(target, depth);
        var compiled = PhotonPipelines.compiled(pipeline, layout);
        if (compiled == null) {
            return false;
        }
        var descriptor = RenderPassDescriptor.builder(() -> label, layout);
        if (target != null) descriptor.withAttachment(target);
        if (depth != null) descriptor.withAttachment(depth);
        try (var pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                area != null ? descriptor.build(area) : descriptor.build())) {
            pass.setPipeline(compiled);
            bind.accept(pass);
            pass.setVertexBuffer(0, geometry.slice());
            pass.draw(3, 1, 0, 0);
        }
        return true;
    }

    private static GpuBuffer triangle() {
        if (triangle == null) {
            var bytes = MemoryUtil.memAlloc(3 * 3 * Float.BYTES);
            try {
                bytes.putFloat(-1).putFloat(-1).putFloat(0)
                        .putFloat(3).putFloat(-1).putFloat(0)
                        .putFloat(-1).putFloat(3).putFloat(0)
                        .flip();
                triangle = RenderSystem.getDevice().createBuffer(() -> "Photon fullscreen triangle",
                        GpuBuffer.USAGE_VERTEX, bytes);
            } finally {
                MemoryUtil.memFree(bytes);
            }
        }
        return triangle;
    }

    // ---- format-converting copies ---------------------------------------------------------------

    private static final RenderPipeline COPY = builder(Photon.id("core/photon_copy"))
            .withLocation(Photon.id("pipeline/copy"))
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("InSampler", UniformType.COMBINED_IMAGE_SAMPLER).build())
            .withColorTargetState(ColorTargetState.DEFAULT)
            .build();

    public static void precompileCopy(GpuFormat format) {
        PhotonPipelines.compile(COPY, PhotonPassLayouts.of(format, null));
    }

    /** A same-size copy across formats (e.g. RGBA8 ↔ RGBA16F), which {@code copyTextureToTexture} cannot do. */
    public static void copy(String label, GpuTextureView source, GpuTextureView destination) {
        var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        draw(label, COPY, destination, pass -> pass.setUniform("InSampler", source, sampler));
    }
}
