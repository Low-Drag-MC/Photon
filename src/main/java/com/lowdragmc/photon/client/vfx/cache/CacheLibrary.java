package com.lowdragmc.photon.client.vfx.cache;

import com.google.common.collect.MapMaker;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.AutoCloseCleaner;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.vfx.cache.SimulationCache.Track;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import org.jetbrains.annotations.Nullable;

/** The simulation caches in use, each once on the GPU however many effects show it. Everything on the render thread. */
public final class CacheLibrary implements ResourceManagerReloadListener {
    public static final CacheLibrary INSTANCE = new CacheLibrary();
    /** How long one stays that nobody asks for. */
    private static final long KEPT = 60_000_000_000L;

    public static final class Loaded {
        private final SimulationCache cache;
        private final Buffers buffers = new Buffers();

        public Loaded(SimulationCache cache) {
            this.cache = cache;
            AutoCloseCleaner.registerRenderThread(this, buffers);
        }

        public SimulationCache cache() {
            return cache;
        }

        /** Goes with this object. */
        public GpuBuffer buffer(GpuDevice device, Track track) {
            return buffers.all.computeIfAbsent(track.system(), any -> {
                var buffer = device.createBuffer("vfx cache", Math.max(1, track.words().length) * 4L);
                var data = ByteBuffer.allocateDirect(track.words().length * 4).order(ByteOrder.nativeOrder());
                data.asIntBuffer().put(track.words());
                var commands = new CommandList(device);
                commands.upload(buffer.all(), data);
                device.submit(commands);
                return buffer;
            });
        }
    }

    private static final class Buffers implements AutoCloseable {
        private final Map<Object, GpuBuffer> all = new HashMap<>();

        @Override
        public void close() {
            all.values().forEach(GpuBuffer::close);
            all.clear();
        }
    }

    private static final class Entry {
        /** Null once it is done. */
        @Nullable
        private CompletableFuture<SimulationCache> reading;
        @Nullable
        private Loaded loaded;
        private long asked;

        private boolean isReading() {
            if (reading == null) return false;
            if (!reading.isDone()) return true;
            var cache = reading.join();
            reading = null;
            loaded = cache == null ? null : new Loaded(cache);
            return false;
        }
    }

    private final Map<ResourceLocation, Entry> entries = new HashMap<>();
    /** What somebody still holds, though nobody has asked for it in a while. */
    private final Map<ResourceLocation, Loaded> held = new MapMaker().weakValues().makeMap();

    private CacheLibrary() {
    }

    private Entry entry(ResourceLocation file) {
        var entry = entries.get(file);
        if (entry == null) {
            entries.put(file, entry = new Entry());
            entry.loaded = held.get(file);
            if (entry.loaded == null) entry.reading = CompletableFuture.supplyAsync(() -> read(file), Util.backgroundExecutor());
        }
        entry.asked = System.nanoTime();
        return entry;
    }

    /** Whether the file is still being read, which begins with the first question for it. */
    public boolean isReading(ResourceLocation file) {
        return entry(file).isReading();
    }

    /** Null when there is no such file, when it is damaged, and as long as it {@link #isReading}. */
    @Nullable
    public Loaded get(ResourceLocation file) {
        var entry = entry(file);
        return entry.isReading() ? null : entry.loaded;
    }

    @Nullable
    private static SimulationCache read(ResourceLocation file) {
        var resource = Minecraft.getInstance().getResourceManager().getResource(file).orElse(null);
        if (resource == null) return null;
        try (var in = resource.open()) {
            return CacheFile.read(in);
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            Photon.LOGGER.error("The simulation cache {} cannot be read", file, e);
            return null;
        }
    }

    /** After the file was written or deleted. Reads it at once. */
    public void refresh(ResourceLocation file) {
        held.remove(file);
        var entry = new Entry();
        entry.reading = CompletableFuture.completedFuture(read(file));
        entry.asked = System.nanoTime();
        entries.put(file, entry);
    }

    /** Lets go of what nobody asks for any more; an effect still showing it keeps it for itself. */
    public void sweep() {
        if (entries.isEmpty()) return;
        long now = System.nanoTime();
        entries.entrySet().removeIf(one -> {
            var entry = one.getValue();
            if (now - entry.asked <= KEPT || entry.isReading()) return false;
            if (entry.loaded != null) held.put(one.getKey(), entry.loaded);
            return true;
        });
    }

    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        entries.clear();
        held.clear();
    }
}
