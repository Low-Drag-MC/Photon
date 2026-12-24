package com.lowdragmc.photon.core.mixins.accessor;

import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.client.renderer.texture.TextureProvider;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** What {@code TextureManager} holds for one location: who makes the texture, and the texture once it was asked for. */
@Mixin(targets = "net.minecraft.client.renderer.texture.TextureManager$Entry")
public interface TextureEntryAccessor {
    @Accessor("provider")
    TextureProvider<?, ?> photon$provider();

    @Accessor("current")
    @Nullable TextureHandle photon$current();
}
