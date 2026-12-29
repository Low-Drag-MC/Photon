package com.lowdragmc.photon.client.vfx.data.points;

import com.lowdragmc.photon.Photon;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import org.jetbrains.annotations.Nullable;

/** Each file is read once, and off the render thread. */
public final class PointClouds implements ResourceManagerReloadListener {
    public static final PointClouds INSTANCE = new PointClouds();
    static final Loaded LOADING = new Loaded(PointCloud.EMPTY, null);

    record Key(ResourceLocation file, boolean zUp, boolean fits, boolean shuffled) {
    }

    /** @param refused why there is nothing in it */
    public record Loaded(PointCloud cloud, @Nullable Component refused) {
    }

    private final Map<Key, CompletableFuture<Loaded>> clouds = new HashMap<>();

    private PointClouds() {
    }

    synchronized Loaded get(Key key) {
        return clouds.computeIfAbsent(key, any -> CompletableFuture.supplyAsync(() -> read(key), Util.backgroundExecutor())).getNow(LOADING);
    }

    private static Loaded read(Key key) {
        try (var in = Minecraft.getInstance().getResourceManager().open(key.file)) {
            var cloud = PlyFile.read(in.readAllBytes());
            if (key.zUp) cloud = cloud.stoodUp();
            if (key.fits) cloud = cloud.fitted();
            return new Loaded(key.shuffled ? cloud.shuffled() : cloud, null);
        } catch (PlyFile.Refused e) {
            Photon.LOGGER.warn("No points from {}: {}", key.file, e.reason.getString());
            return new Loaded(PointCloud.EMPTY, e.reason);
        } catch (FileNotFoundException e) {
            Photon.LOGGER.warn("No points: there is no {}", key.file);
            return new Loaded(PointCloud.EMPTY, Component.translatable("photon.points.refused.missing", key.file.toString()));
        } catch (IOException e) {
            Photon.LOGGER.warn("No points from {}", key.file, e);
            return new Loaded(PointCloud.EMPTY, Component.translatable("photon.points.refused.unreadable", key.file.toString()));
        }
    }

    /** Reads it again the next time, for one that was changed. */
    public synchronized void forget(ResourceLocation file) {
        clouds.keySet().removeIf(key -> key.file.equals(file));
    }

    @Override
    public synchronized void onResourceManagerReload(ResourceManager manager) {
        clouds.clear();
    }
}
