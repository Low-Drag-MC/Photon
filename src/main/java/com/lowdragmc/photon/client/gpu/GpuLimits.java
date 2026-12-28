package com.lowdragmc.photon.client.gpu;

/**
 * @param storageBindings   storage buffers one kernel can bind
 * @param storageAlignment  the multiple a storage slice's offset has to be of
 * @param uniformAlignment  the multiple a uniform slice's offset has to be of
 * @param maxGroups         work groups of one dispatch in x
 */
public record GpuLimits(int storageBindings, int storageAlignment, int uniformAlignment, int maxGroups) {
}
