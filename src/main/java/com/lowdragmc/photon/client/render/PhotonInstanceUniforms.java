package com.lowdragmc.photon.client.render;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;

/**
 * The {@code PhotonInstanceInfo} std140 block of a tile / model instanced draw: how many texels a particle's
 * {@code PhotonData} record spans, which UV channels a texture sheet drives, where the draw's first record sits, and
 * whether {@code PhotonMeshAttr} holds the mesh's own attributes. 1.21 set these as four {@code glUniform1i}s per
 * draw; a pipeline has no free uniforms, so they are one block a frame per distinct value, in the frame's transient
 * memory ({@link PhotonUploads#block}). Render thread, outside a render pass.
 */
public final class PhotonInstanceUniforms {

    public static final String BLOCK = "PhotonInstanceInfo";

    /** std140: four ints = 16 B. MIRRORED FROM the {@code PhotonInstanceInfo} blocks of {@code particle.glsl}. */
    public record Values(int dataTexels, int uvAnimMask, int instanceBase, boolean hasMeshAttr) {
    }

    private static final PhotonFrameBlocks<Values> BLOCKS = new PhotonFrameBlocks<>(16, (v, std140) -> std140
            .putInt(Math.max(1, v.dataTexels()))
            .putInt(v.uvAnimMask())
            .putInt(v.instanceBase())
            .putInt(v.hasMeshAttr() ? 1 : 0));

    private PhotonInstanceUniforms() {
    }

    public static GpuBufferSlice sliceFor(Values values) {
        return BLOCKS.sliceFor(values);
    }

    public static void endFrame() {
        BLOCKS.clear();
    }
}
