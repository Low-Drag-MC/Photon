package com.lowdragmc.photon.core.mixins.accessor;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A copy of a mesh keeps its index buffer ({@code PassState.drawForeign}): only sorting sets one otherwise. */
@Mixin(MeshData.class)
public interface MeshDataAccessor {
    @Accessor("indexBuffer")
    void photon$setIndexBuffer(ByteBufferBuilder.Result indexBuffer);
}
