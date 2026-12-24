package com.lowdragmc.photon.core.mixins.iris;

import com.google.common.collect.ImmutableList;
import it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import net.irisshaders.iris.gl.texture.TextureAccess;
import net.irisshaders.iris.pipeline.CompositeRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(CompositeRenderer.class)
public interface CompositeRendererAccessor {
    /** Elements are {@code CompositeRenderer$Pass}; read them through {@link CompositePassAccessor}. */
    @Accessor("passes")
    ImmutableList<?> photon$passes();

    /** The pack's own textures, by the name of the sampler they stand in for. */
    @Accessor("customTextureIds")
    Object2ObjectMap<String, TextureAccess> photon$customTextureIds();
}
