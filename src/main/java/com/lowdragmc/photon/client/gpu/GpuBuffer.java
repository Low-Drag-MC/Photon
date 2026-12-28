package com.lowdragmc.photon.client.gpu;

/** Its users take a {@link GpuSlice}, so that several small buffers can later share one allocation. */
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
