package com.lowdragmc.photon.client.vfx.cache;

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
        @Nullable
        private final Loaded loaded;
        private long asked = System.nanoTime();

        private Entry(@Nullable Loaded loaded) {
            this.loaded = loaded;
        }
    }

    private final Map<ResourceLocation, Entry> entries = new HashMap<>();

    private CacheLibrary() {
    }

    /** Null when there is no such file, or it is damaged. */
    @Nullable
    public Loaded get(ResourceLocation file) {
        var entry = entries.computeIfAbsent(file, location -> new Entry(load(location)));
        entry.asked = System.nanoTime();
        return entry.loaded;
    }

    @Nullable
    private static Loaded load(ResourceLocation file) {
        var resource = Minecraft.getInstance().getResourceManager().getResource(file).orElse(null);
        if (resource == null) return null;
        try (var in = resource.open()) {
            return new Loaded(CacheFile.read(in));
        } catch (IOException | OutOfMemoryError e) {
            Photon.LOGGER.error("The simulation cache {} cannot be read", file, e);
            return null;
        }
    }

    /** After the file was written or deleted. */
    public void refresh(ResourceLocation file) {
        entries.remove(file);
    }

    /** Lets go of what nobody asks for any more; an effect still showing it keeps it for itself. */
    public void sweep() {
        if (entries.isEmpty()) return;
        long now = System.nanoTime();
        entries.values().removeIf(entry -> now - entry.asked > KEPT);
    }

    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        entries.clear();
    }
}
