package com.lowdragmc.photon.client.render;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.DynamicUniformStorage;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/**
 * A std140 block whose values move from frame to frame, written once per distinct value into this frame's slots of a
 * fenced ring (vanilla's {@link DynamicUniformStorage}). A slice lasts until {@link #endFrame}, as the baked draws that
 * bind it do. Render thread only, outside a render pass.
 */
final class PhotonFrameUniforms<T extends DynamicUniformStorage.DynamicUniform> {

    private static final int INITIAL_CAPACITY = 16;

    private final String label;
    private final int size;
    private final Map<T, GpuBufferSlice> written = new HashMap<>();
    @Nullable
    private DynamicUniformStorage<T> storage;

    PhotonFrameUniforms(String label, int size) {
        this.label = label;
        this.size = size;
    }

    GpuBufferSlice slice(T value) {
        RenderSystem.assertOnRenderThread();
        var slice = written.get(value);
        if (slice == null) {
            if (storage == null) {
                storage = new DynamicUniformStorage<>(label, size, INITIAL_CAPACITY);
            }
            slice = storage.writeUniform(value);
            written.put(value, slice);
        }
        return slice;
    }

    void endFrame() {
        written.clear();
        if (storage != null) {
            storage.endFrame();
        }
    }
}
