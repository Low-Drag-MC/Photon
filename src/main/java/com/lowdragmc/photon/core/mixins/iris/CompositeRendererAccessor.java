package com.lowdragmc.photon.core.mixins.iris;

import com.google.common.collect.ImmutableList;
import net.irisshaders.iris.pipeline.CompositeRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(CompositeRenderer.class)
public interface CompositeRendererAccessor {
    /** Elements are {@code CompositeRenderer$Pass}; read them through {@link CompositePassAccessor}. */
    @Accessor("passes")
    ImmutableList<?> photon$passes();
}
