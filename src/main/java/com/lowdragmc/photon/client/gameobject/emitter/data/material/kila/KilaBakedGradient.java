package com.lowdragmc.photon.client.gameobject.emitter.data.material.kila;

import com.lowdragmc.lowdraglib2.math.GradientColor;
import com.lowdragmc.photon.client.AutoCloseCleaner;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.GradientMode;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.joml.Vector2f;
import org.joml.Vector4f;

import javax.annotation.Nullable;
import java.util.function.Supplier;

/** A gradient baked into a 256x1 texture for the shader to look up, re-baked whenever its stops changed. */
public final class KilaBakedGradient {
    static final int WIDTH = 256;

    private final GradientColor gradient;
    private final Supplier<GradientMode> mode;
    @Nullable
    private DynamicTexture baked;
    private long bakedHash;

    KilaBakedGradient(GradientColor gradient) {
        this(gradient, () -> GradientMode.Blend);
    }

    KilaBakedGradient(GradientColor gradient, Supplier<GradientMode> mode) {
        this.gradient = gradient;
        this.mode = mode;
    }

    /** The baked texture, re-baked first if the stops moved. Uploads: render thread, outside any render pass. */
    GpuTextureView textureView() {
        RenderSystem.assertOnRenderThread();
        long hash = hash();
        if (baked == null) {
            baked = new DynamicTexture(() -> "Kila gradient", WIDTH, 1, false);
            AutoCloseCleaner.registerRenderThread(this, baked);
            bakedHash = hash + 1;
        }
        if (hash != bakedHash) {
            var pixels = baked.getPixels();
            var mode = GradientMode.orBlend(this.mode.get());
            for (int x = 0; x < WIDTH; x++) {
                pixels.setPixel(x, 0, mode.getColor(gradient, x / (WIDTH - 1f)));
            }
            baked.upload();
            bakedHash = hash;
        }
        return baked.getTextureView();
    }

    private long hash() {
        long hash = 17 + GradientMode.orBlend(mode.get()).ordinal();
        for (var stop : gradient.getRgbP()) {
            hash = hash * 31 + Float.floatToIntBits(stop.x());
            hash = hash * 31 + Float.floatToIntBits(stop.y());
            hash = hash * 31 + Float.floatToIntBits(stop.z());
            hash = hash * 31 + Float.floatToIntBits(stop.w());
        }
        for (var stop : gradient.getAP()) {
            hash = hash * 31 + Float.floatToIntBits(stop.x());
            hash = hash * 31 + Float.floatToIntBits(stop.y());
        }
        return hash;
    }

    /** {@code into} takes the stops of {@code from}; the field stays the same object, which the baker holds. */
    static void copy(GradientColor from, GradientColor into) {
        into.getRgbP().clear();
        from.getRgbP().forEach(stop -> into.getRgbP().add(new Vector4f(stop)));
        into.getAP().clear();
        from.getAP().forEach(stop -> into.getAP().add(new Vector2f(stop)));
    }
}
