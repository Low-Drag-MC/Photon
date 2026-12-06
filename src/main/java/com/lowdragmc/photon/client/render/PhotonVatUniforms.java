package com.lowdragmc.photon.client.render;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.buffers.Std140Builder;
import net.minecraft.client.renderer.DynamicUniformStorage;

import java.nio.ByteBuffer;

/**
 * The {@code PhotonVatInfo} std140 block — how a {@code PHOTON_VAT} draw is told to read the baked pose table bound
 * as {@code PhotonVat}. 1.21 pushed these as two free-standing uniforms ({@code ivec2 PhotonVatSize}, {@code vec4
 * PhotonVatParams}); a 26.1 pipeline has no free uniforms, so they are one block a frame per distinct value — a
 * timeline-driven or random phase moves the clip position every frame.
 */
public final class PhotonVatUniforms {

    /** std140: ivec2 Size (vertices a frame, frames) padded to 16, then vec4 Params
     *  (clip position, weight on the per-particle random, weight on the particle's t, flags) = 32 B — flags
     *  +1 blend adjacent frames, +2 clamp the phase ({@code VertexAnimation.setPhase}).
     *  MIRRORED FROM the PHOTON_VAT block of {@code particle.glsl}. */
    public record Values(int vertexCount, int frames,
                         float base, float randomWeight, float tWeight, float flags)
            implements DynamicUniformStorage.DynamicUniform {

        public static Values of(int vertexCount, int frames, float[] phase) {
            return new Values(vertexCount, frames, phase[0], phase[1], phase[2], phase[3]);
        }

        @Override
        public void write(ByteBuffer buffer) {
            Std140Builder.intoBuffer(buffer)
                    .putIVec2(vertexCount, frames)
                    // putVec4 aligns to 16, so Params lands at 16 and the block ends at 32
                    .putVec4(base, randomWeight, tWeight, flags);
        }
    }

    private static final PhotonFrameUniforms<Values> BLOCKS = new PhotonFrameUniforms<>("PhotonVatInfo UBO", 32);

    private PhotonVatUniforms() {
    }

    public static GpuBufferSlice sliceFor(Values values) {
        return BLOCKS.slice(values);
    }

    public static void endFrame() {
        BLOCKS.endFrame();
    }
}
