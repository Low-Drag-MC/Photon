package com.lowdragmc.photon.core.mixins.accessor;

import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.Optional;

/** The way to the texture of a render type. */
public interface RenderTypeAccessors {
    @Mixin(targets = "net.minecraft.client.renderer.RenderType$CompositeRenderType")
    interface Type {
        @Accessor("state")
        RenderType.CompositeState photon$state();
    }

    @Mixin(RenderType.CompositeState.class)
    interface State {
        @Accessor("textureState")
        RenderStateShard.EmptyTextureStateShard photon$textureState();
    }

    @Mixin(RenderStateShard.EmptyTextureStateShard.class)
    interface Texture {
        @Invoker("cutoutTexture")
        Optional<ResourceLocation> photon$texture();
    }
}
