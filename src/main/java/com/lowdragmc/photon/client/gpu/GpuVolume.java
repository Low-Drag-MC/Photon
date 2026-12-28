package com.lowdragmc.photon.client.gpu;


/** A three-dimensional texture that never changes. */
public interface GpuVolume extends AutoCloseable {

    GpuTexture sampled(boolean linear, boolean repeat);

    @Override
    void close();
}
