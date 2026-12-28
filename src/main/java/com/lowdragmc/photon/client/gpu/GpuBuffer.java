package com.lowdragmc.photon.client.gpu;

/**
 * A block of GPU memory. Kernels, uniform blocks, indirect arguments and vertex fetch all take a {@link GpuSlice} of
 * one, so several small buffers can later share one allocation without their users noticing.
 */
public interface GpuBuffer extends AutoCloseable {
    String label();

    /** In bytes. */
    long size();

    boolean isClosed();

    default GpuSlice slice(long offset, long size) {
        return new GpuSlice(this, offset, size);
    }

    default GpuSlice all() {
        return new GpuSlice(this, 0, size());
    }

    @Override
    void close();
}
