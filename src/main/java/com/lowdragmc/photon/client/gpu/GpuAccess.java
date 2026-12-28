package com.lowdragmc.photon.client.gpu;

public enum GpuAccess {
    READ,
    WRITE,
    READ_WRITE;

    public boolean writes() {
        return this != READ;
    }
}
