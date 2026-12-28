package com.lowdragmc.photon.client.vfx.data.volume;

import com.lowdragmc.photon.Photon;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.Util;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import org.jetbrains.annotations.Nullable;

/** Volumes by what they are made from, each made once and off the render thread. The shared one is for files. */
public final class VolumeCache implements ResourceManagerReloadListener {
    public static final VolumeCache INSTANCE = new VolumeCache();

    private final Map<Object, CompletableFuture<Volume>> volumes = new ConcurrentHashMap<>();

    VolumeCache() {
    }

    /** @param key says all there is to know about how to make it, compared by {@code equals} */
    @Nullable
    public Volume get(Object key, Callable<Volume> make) {
        return volumes.computeIfAbsent(key, any -> CompletableFuture.supplyAsync(() -> {
            try {
                return make.call();
            } catch (Exception e) {
                Photon.LOGGER.warn("No volume from {}", key, e);
                return null;
            }
        }, Util.backgroundExecutor())).getNow(null);
    }

    public void invalidate(Object key) {
        volumes.remove(key);
    }

    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        volumes.clear();
    }
}
