package com.lowdragmc.photon.client.gameobject.emitter.data.model;

import net.minecraft.resources.ResourceLocation;

/**
 * One of the textures that are drawn on the same faces, one over the other.
 *
 * @param tint ARGB
 */
public record TextureLayer(ResourceLocation texture, int tint) {
}
