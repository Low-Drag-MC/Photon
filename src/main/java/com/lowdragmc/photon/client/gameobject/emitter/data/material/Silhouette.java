package com.lowdragmc.photon.client.gameobject.emitter.data.material;

import net.minecraft.resources.ResourceLocation;

/** A texture whose alpha says where there is something, and the part of it a particle shows. */
public record Silhouette(ResourceLocation texture, float u0, float v0, float u1, float v1) {
    public Silhouette(ResourceLocation texture) {
        this(texture, 0, 0, 1, 1);
    }
}
