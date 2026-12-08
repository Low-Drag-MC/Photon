package com.lowdragmc.photon.client.render;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;

/**
 * The {@code PhotonVatInfo} std140 block — how a {@code PHOTON_VAT} draw is told to read the baked pose table bound
 * as {@code PhotonVat}. 1.21 pushed these as two free-standing uniforms ({@code ivec2 PhotonVatSize}, {@code vec4
 * PhotonVatParams}); a pipeline has no free uniforms, so they are one block a frame per distinct value — a
 * timeline-driven or random phase moves the clip position every frame — in the frame's transient memory
 * ({@link PhotonUploads#block}). Render thread, outside a render pass.
 */
public final class PhotonVatUniforms {

    public static final String UBO_NAME = "PhotonVatInfo";

    /** std140: ivec2 Size (vertices a frame, frames) padded to 16, then vec4 Params (base, random weight, t weight,
     *  flags: +1 blend adjacent frames, +2 clamp the phase, +4 the phase follows the first custom-data stream —
     *  {@code VertexAnimation.setPhase}). MIRRORED FROM the PHOTON_VAT block of {@code particle.glsl}. */
    public record Values(int vertexCount, int frames,
                         float base, float randomWeight, float tWeight, float flags) {

        public static Values of(int vertexCount, int frames, float[] phase) {
            return new Values(vertexCount, frames, phase[0], phase[1], phase[2], phase[3]);
        }
    }

    private static final PhotonFrameBlocks<Values> BLOCKS = new PhotonFrameBlocks<>(32, (v, std140) -> std140
            .putIVec2(v.vertexCount(), v.frames())
            // putVec4 aligns to 16, so Params lands at 16 and the block ends at 32
            .putVec4(v.base(), v.randomWeight(), v.tWeight(), v.flags()));

    private PhotonVatUniforms() {
    }

    public static GpuBufferSlice sliceFor(Values values) {
        return BLOCKS.sliceFor(values);
    }

    public static void endFrame() {
        BLOCKS.clear();
    }
}
