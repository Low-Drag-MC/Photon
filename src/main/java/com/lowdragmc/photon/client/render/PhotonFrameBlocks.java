package com.lowdragmc.photon.client.render;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.systems.RenderSystem;

import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * One std140 block per distinct value, in transient memory. A cached block is reused only while its memory is live:
 * any submit reclaims it, and an LDLib2 window presents with a submit of its own after Photon's frame has ended.
 * Render thread, outside a render pass.
 */
final class PhotonFrameBlocks<V> {
    private final int size;
    private final BiConsumer<V, Std140Builder> fill;
    private final Map<V, GpuBufferSlice> written = new HashMap<>();

    PhotonFrameBlocks(int size, BiConsumer<V, Std140Builder> fill) {
        this.size = size;
        this.fill = fill;
    }

    GpuBufferSlice sliceFor(V value) {
        RenderSystem.assertOnRenderThread();
        var slice = written.get(value);
        if (slice == null || slice.buffer().isClosed()) {
            slice = PhotonUploads.block(size, std140 -> fill.accept(value, std140));
            written.put(value, slice);
        }
        return slice;
    }

    void clear() {
        written.clear();
    }
}
