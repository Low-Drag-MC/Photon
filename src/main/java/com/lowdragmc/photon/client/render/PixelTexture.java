package com.lowdragmc.photon.client.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;

import java.util.function.Supplier;
import javax.annotation.Nullable;

/**
 * A texture written from {@link #pixels()}, which stay on the CPU to be edited and uploaded again. Repeats, unfiltered.
 * Render thread only.
 */
public final class PixelTexture implements TextureHandle, AutoCloseable {
    private final NativeImage pixels;
    private final TextureResources resources;
    @Nullable
    private Identifier id;

    public PixelTexture(Supplier<String> label, int width, int height) {
        this(label, new NativeImage(width, height, true));
    }

    /** Takes over {@code pixels}, already uploaded when this returns. */
    public PixelTexture(Supplier<String> label, NativeImage pixels) {
        RenderSystem.assertOnRenderThread();
        this.pixels = pixels;
        this.resources = TextureResources.from2dImage(label, pixels);
    }

    public NativeImage pixels() {
        return pixels;
    }

    /** No pass may be open. */
    public void upload() {
        pixels.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), resources.texture());
    }

    /** Makes the texture reachable under {@code id} until it closes. */
    public PixelTexture register(Identifier id) {
        this.id = id;
        Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(resources));
        return this;
    }

    @Nullable
    public Identifier id() {
        return id;
    }

    public TextureResources resources() {
        return resources;
    }

    @Override
    public GpuTextureView textureView() {
        return resources.textureView();
    }

    @Override
    public GpuSampler sampler() {
        return resources.sampler();
    }

    @Override
    public void close() {
        if (id != null) {
            // the manager does not own what it was given
            Minecraft.getInstance().getTextureManager().release(id);
            id = null;
        }
        resources.close();
        pixels.close();
    }
}
