package com.lowdragmc.photon.client.gpu;

/**
 * @param id     the texture object of the backend in use
 * @param volume whether it is one of {@link GpuDevice#createVolume}, for a {@code sampler3D}
 */
public record GpuTexture(int id, boolean linear, boolean repeat, boolean volume) {

    public GpuTexture(int id, boolean linear, boolean repeat) {
        this(id, linear, repeat, false);
    }
}
