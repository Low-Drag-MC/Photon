package com.lowdragmc.photon.client.gpu;

/**
 * @param uniformAlignment the multiple a uniform slice's offset has to be of
 * @param longAtomics      whether kernels can add to 64 bits of a buffer at once, as {@code GL_NV_shader_atomic_int64} does
 */
public record GpuLimits(int uniformAlignment, boolean longAtomics) {
}
