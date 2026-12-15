package com.lowdragmc.photon.core.mixins.iris;

import com.mojang.blaze3d.vertex.VertexBuffer;
import net.irisshaders.iris.pathways.FullScreenQuadRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Iris binds this quad once per composite chain and every pass only draws it, so a cut that binds any
 * other vertex array must re-bind the quad. 1.8.12 has no {@code bind()} for that, and calling
 * {@code begin()} again would overwrite the binding {@code end()} restores.
 */
@Mixin(FullScreenQuadRenderer.class)
public interface FullScreenQuadRendererAccessor {
    @Accessor("quad")
    VertexBuffer photon$quad();
}
