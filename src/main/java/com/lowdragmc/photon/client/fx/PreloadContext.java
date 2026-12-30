package com.lowdragmc.photon.client.fx;

import com.lowdragmc.photon.client.ShaderBuild;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import java.util.function.BooleanSupplier;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * Collects what an effect needs before its first frame, for {@link FXHelper#preload} and
 * {@link FXHelper#preloadNow}. FX objects ({@link IFXObject#preload}) and materials ({@code IMaterial#preload})
 * report into it. A synchronous preload serves each request on the spot; an asynchronous one decodes textures
 * off-thread and spreads render-thread work over frames.
 */
@OnlyIn(Dist.CLIENT)
public interface PreloadContext {
    /** A texture the effect binds by location, loaded through the vanilla texture manager. */
    void texture(ResourceLocation location);

    /** GL work such as compiling a program variant. Always runs on the render thread, one job per frame slice when asynchronous. */
    void onRenderThread(Runnable job);

    /**
     * Render-thread work that has to wait for something the driver does by itself, such as shaders it compiles on
     * threads of its own. A synchronous preload does not wait: {@code job} has to manage.
     */
    default void whenReady(BooleanSupplier ready, Runnable job) {
        onRenderThread(job);
    }

    /**
     * Has the driver compile a shader on threads of its own.
     *
     * @param creating see {@link ShaderBuild#begin}
     */
    default void shader(Runnable creating) {
        onRenderThread(() -> {
            var build = ShaderBuild.begin(creating);
            if (build != null) whenReady(build::isReady, creating);
        });
    }

    /** CPU work that needs no GL, such as decoding an image; on a worker thread when asynchronous. */
    default void offThread(Runnable job) {
        onRenderThread(job);
    }

    /** Render-thread work once all else is done, or has failed. */
    default void afterwards(Runnable job) {
        onRenderThread(job);
    }

    /** Another effect this one spawns, e.g. from a sub-emitter. Each effect is preloaded once per request. */
    void fx(ResourceLocation fxLocation);

    /**
     * Whether the effect's timeline animates {@code object}'s config value at {@code path}, a runtime binding
     * path such as {@code renderer.useGPUInstance}. Both of its states then have to be warmed.
     */
    boolean isAnimated(IFXObject object, String path);
}
