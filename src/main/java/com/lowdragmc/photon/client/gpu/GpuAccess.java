package com.lowdragmc.photon.client.gpu;

/** What a dispatch does to a storage buffer; {@link CommandList} derives the barriers from it. */
public enum GpuAccess {
    READ,
    WRITE,
    READ_WRITE;

    public boolean writes() {
        return this != READ;
    }
}
