package com.lowdragmc.photon.client.render.pass;

import com.lowdragmc.photon.client.render.PhotonPipelines;
import com.lowdragmc.photon.core.mixins.accessor.MeshDataAccessor;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.lwjgl.opengl.GL14;
import org.lwjgl.system.MemoryUtil;

import javax.annotation.Nullable;
import java.nio.ByteBuffer;
import java.util.Objects;

/**
 * What a pass draws its draws as: onto the frame or into the deferred layer ({@link PassForm#LAYER}), and which part of
 * a portal it is drawing, if any ({@link PassForm#PORTAL_COVERAGE}, {@link PassForm#PORTAL_INSIDE},
 * {@link PassForm#PORTAL_OUTSIDE}). The layer form applies first, the portal one over it — the order NeoForge's
 * modifier stack applies them in for {@link #drawForeign}, so both paths derive the same pipeline. Render thread.
 */
public record PassState(boolean layer, @Nullable PassForm portal) {
    public static final PassState IN_PLACE = new PassState(false, null);
    public static final PassState LAYER = new PassState(true, null);
    /** A portal mask drawing its coverage: that target is neither the frame nor the layer. */
    public static final PassState COVERAGE = new PassState(false, PassForm.PORTAL_COVERAGE);

    /** The pass this one is drawing a portal's {@code part} in. */
    public PassState in(PassForm part) {
        return new PassState(layer, part);
    }

    /** {@code base} as this pass draws it. */
    public RenderPipeline pipeline(RenderPipeline base) {
        var pipeline = layer ? PassForms.apply(PassForm.LAYER, base) : base;
        return portal == null ? pipeline : PassForms.apply(portal, pipeline);
    }

    /**
     * Run {@code draw} of {@code drawn} under its blend equation. 26.1 pipelines cannot hold one, so the non-ADD ones are
     * a raw-GL escape around the draw (the encoder never sets the equation, so it holds for the draw).
     */
    public static void withEquation(RenderPipeline drawn, Runnable draw) {
        var equation = PhotonPipelines.blendEquation(drawn);
        if (equation == PhotonPipelines.BLEND_EQUATION_ADD) {
            draw.run();
            return;
        }
        GL14.glBlendEquation(equation);
        try {
            draw.run();
        } finally {
            GL14.glBlendEquation(GL14.GL_FUNC_ADD);
        }
    }

    /**
     * Draw a render type Photon has no draw of its own for — a third-party material's — the way its owner draws it
     * ({@code RenderType.draw}: its textures and transforms, and whatever hooks that draw), but into this pass's
     * {@code color} and {@code depth} (the engine's output overrides) and as this pass's form of its pipeline (the
     * NeoForge modifiers, under the stencil reference the caller set).
     *
     * @param keepMesh {@code RenderType.draw} closes what it draws: true draws a copy, for a mesh drawn again later
     */
    public void drawForeign(RenderType type, MeshData mesh, GpuTextureView color, @Nullable GpuTextureView depth,
                            boolean keepMesh) {
        RenderSystem.assertOnRenderThread();
        try (var copyStorage = keepMesh ? ByteBufferBuilder.exactlySized(sizeOf(mesh)) : null) {
            var drawn = copyStorage == null ? mesh : copy(mesh, copyStorage);
            var outputColor = RenderSystem.outputColorTextureOverride;
            var outputDepth = RenderSystem.outputDepthTextureOverride;
            RenderSystem.outputColorTextureOverride = color;
            RenderSystem.outputDepthTextureOverride = depth;
            try {
                withModifiers(() -> withEquation(pipeline(type.pipeline()), () -> type.draw(drawn)));
            } finally {
                RenderSystem.outputColorTextureOverride = outputColor;
                RenderSystem.outputDepthTextureOverride = outputDepth;
                if (drawn != mesh) {
                    drawn.close();
                }
            }
        }
    }

    /** Run {@code draw} with this pass's forms as NeoForge's modifiers: what a render type's own draw is drawn as. */
    public void withModifiers(Runnable draw) {
        var pushed = 0;
        try {
            // NeoForge applies the modifier pushed last first: the portal's goes on below the layer's
            if (portal != null) {
                RenderSystem.pushPipelineModifier(portal.key);
                pushed++;
            }
            if (layer) {
                RenderSystem.pushPipelineModifier(PassForm.LAYER.key);
                pushed++;
            }
            draw.run();
        } finally {
            while (pushed-- > 0) {
                RenderSystem.popPipelineModifier();
            }
        }
    }

    private static int sizeOf(MeshData mesh) {
        var index = mesh.indexBuffer();
        return Math.max(1, mesh.vertexBuffer().remaining() + (index == null ? 0 : index.remaining()));
    }

    private static MeshData copy(MeshData mesh, ByteBufferBuilder storage) {
        var copy = new MeshData(slice(mesh.vertexBuffer(), storage), mesh.drawState());
        var index = mesh.indexBuffer();
        if (index != null) {
            ((MeshDataAccessor) copy).photon$setIndexBuffer(slice(index, storage));
        }
        return copy;
    }

    private static ByteBufferBuilder.Result slice(ByteBuffer source, ByteBufferBuilder storage) {
        var bytes = source.remaining();
        MemoryUtil.memCopy(MemoryUtil.memAddress(source), storage.reserve(bytes), bytes);
        return Objects.requireNonNull(storage.build());
    }
}
