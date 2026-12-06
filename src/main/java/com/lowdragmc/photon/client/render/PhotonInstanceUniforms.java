package com.lowdragmc.photon.client.render;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.buffers.Std140Builder;
import net.minecraft.client.renderer.DynamicUniformStorage;

import java.nio.ByteBuffer;

/**
 * The {@code PhotonInstanceInfo} std140 block of a tile / model instanced draw: how many texels a particle's
 * {@code PhotonData} record spans, which UV channels a texture sheet drives, where the draw's first record sits, and
 * whether {@code PhotonMeshAttr} holds the mesh's own attributes. 1.21 set these as four {@code glUniform1i}s per
 * draw; a 26.1 pipeline has no free uniforms, so they are one block a frame per distinct value.
 */
public final class PhotonInstanceUniforms {

    public static final String BLOCK = "PhotonInstanceInfo";

    /** std140: four ints = 16 B. MIRRORED FROM the {@code PhotonInstanceInfo} blocks of {@code particle.glsl}. */
    public record Values(int dataTexels, int uvAnimMask, int instanceBase, boolean hasMeshAttr)
            implements DynamicUniformStorage.DynamicUniform {

        @Override
        public void write(ByteBuffer buffer) {
            Std140Builder.intoBuffer(buffer)
                    .putInt(Math.max(1, dataTexels))
                    .putInt(uvAnimMask)
                    .putInt(instanceBase)
                    .putInt(hasMeshAttr ? 1 : 0);
        }
    }

    private static final PhotonFrameUniforms<Values> BLOCKS = new PhotonFrameUniforms<>("PhotonInstanceInfo UBO", 16);

    private PhotonInstanceUniforms() {
    }

    public static GpuBufferSlice sliceFor(Values values) {
        return BLOCKS.slice(values);
    }

    public static void endFrame() {
        BLOCKS.endFrame();
    }
}
