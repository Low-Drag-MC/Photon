package com.lowdragmc.photon.client.gpu;

/** Memory of the GPU that a command reads or writes. */
public sealed interface GpuRange permits GpuSlice, GpuVolume {

    Object resource();

    /** @param other of the same {@link #resource} */
    boolean overlaps(GpuRange other);
}
