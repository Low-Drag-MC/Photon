package com.lowdragmc.photon.client.gpu;

/**
 * A sampled texture and how to sample it.
 *
 * @param id     the texture object of the backend in use
 * @param linear filter between texels rather than take the nearest
 * @param repeat wrap around outside 0..1 rather than hold the edge
 * @param volume whether it is one of {@link GpuDevice#createVolume}, for a {@code sampler3D}
 */
public record GpuTexture(int id, boolean linear, boolean repeat, boolean volume) {

    public GpuTexture(int id, boolean linear, boolean repeat) {
        this(id, linear, repeat, false);
    }
}
