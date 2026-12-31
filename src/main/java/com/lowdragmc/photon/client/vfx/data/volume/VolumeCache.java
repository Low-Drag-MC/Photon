package com.lowdragmc.photon.client.vfx.data.volume;

import com.lowdragmc.photon.Photon;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import org.jetbrains.annotations.Nullable;

/** Volumes by what they are made from, each made once and off the render thread. The shared one is for files. */
public final class VolumeCache implements ResourceManagerReloadListener {
    public static final VolumeCache INSTANCE = new VolumeCache();

    private final Map<Object, CompletableFuture<Volume>> volumes;

    private VolumeCache() {
        volumes = new HashMap<>();
    }

    /** @param most how many it keeps, those that were asked for last */
    VolumeCache(int most) {
        volumes = new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<Object, CompletableFuture<Volume>> eldest) {
                if (size() <= most) return false;
                // one that has not been begun yet never will be
                eldest.getValue().cancel(false);
                return true;
            }
        };
    }

    /** @param key says all there is to know about how to make it, compared by {@code equals} */
    @Nullable
    public synchronized Volume get(Object key, Callable<Volume> make) {
        return volumes.computeIfAbsent(key, any -> CompletableFuture.supplyAsync(() -> {
            try {
                return make.call();
            } catch (Exception | OutOfMemoryError e) {
                Photon.LOGGER.warn("No volume from {}", key, e);
                return null;
            }
        }, Util.backgroundExecutor())).getNow(null);
    }

    /** Whether it has been asked for, and is still being made. */
    public synchronized boolean isUnderWay(Object key) {
        var made = volumes.get(key);
        return made != null && !made.isDone();
    }

    public synchronized void invalidate(Object key) {
        volumes.remove(key);
    }

    @Override
    public synchronized void onResourceManagerReload(ResourceManager manager) {
        volumes.clear();
    }
}
