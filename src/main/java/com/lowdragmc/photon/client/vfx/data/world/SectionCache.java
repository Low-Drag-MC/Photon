package com.lowdragmc.photon.client.vfx.data.world;

import com.lowdragmc.photon.client.AutoCloseCleaner;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/** The sections of one level that some effect looks at, in one buffer they all share. Render thread only. */
public final class SectionCache {
    private static final int FIRST_SLOTS = 32;
    /** Of 16 KB at most each: together as large as every driver allows one buffer to be. */
    private static final int MOST_SLOTS = 8192;
    private static int most = MOST_SLOTS;

    static final class Section {
        final long key;
        /** One more than where in the pool it is; 0 when all of it is {@link #value}, -1 when there was no room for it. */
        int slot;
        int value;
        @Nullable
        private Object stamp;
        private int users;

        private Section(long key) {
            this.key = key;
        }
    }

    /** The caches of a level, apart from it so that they can be closed after it is gone. */
    private static final class OfLevel implements AutoCloseable {
        private final Map<SectionField, SectionCache> byField = new HashMap<>();

        @Override
        public void close() {
            byField.values().forEach(SectionCache::close);
            byField.clear();
        }
    }

    private static final Map<Level, OfLevel> LEVELS = Collections.synchronizedMap(new WeakHashMap<>());

    private final SectionField field;
    private final Long2ObjectOpenHashMap<Section> sections = new Long2ObjectOpenHashMap<>();
    private final IntArrayList free = new IntArrayList();
    private final int[] scratch;
    private final GpuDevice device;
    private GpuBuffer pool;
    private int slots = FIRST_SLOTS;
    private int used;
    private long version = Long.MIN_VALUE;
    private int revision;
    private boolean released;
    private boolean closed;

    private SectionCache(SectionField field, GpuDevice device) {
        this.field = field;
        this.device = device;
        this.scratch = new int[field.words()];
        this.pool = device.createBuffer("vfx sections", bytes(slots));
    }

    static SectionCache of(Level level, SectionField field) {
        var caches = LEVELS.get(level);
        if (caches == null) {
            caches = new OfLevel();
            LEVELS.put(level, caches);
            AutoCloseCleaner.registerRenderThread(level, caches);
        }
        return caches.byField.computeIfAbsent(field, key -> new SectionCache(key, Objects.requireNonNull(GpuDevice.get())));
    }

    public static void levelUnloaded(Level level) {
        var caches = LEVELS.remove(level);
        if (caches != null) caches.close();
    }

    private void close() {
        closed = true;
        sections.clear();
        pool.close();
    }

    boolean isClosed() {
        return closed;
    }

    GpuBuffer pool() {
        return pool;
    }

    /** Changes with every section that moves or turns into a single value. */
    int revision() {
        return revision;
    }

    public int resident() {
        return used - free.size();
    }

    /** For tests: how many sections have room, or -1 for as many as usual. */
    public static void setMost(int most) {
        SectionCache.most = most < 0 ? MOST_SLOTS : most;
    }

    boolean isFull() {
        if (resident() >= most && released) dropUnused();
        return resident() >= most;
    }

    private long bytes(int slots) {
        return (long) slots * field.words() * 4;
    }

    Section acquire(Level level, long key, CommandList commands) {
        var section = sections.get(key);
        if (section == null) {
            section = new Section(key);
            sections.put(key, section);
            // before it loads, which drops what nobody uses when there is no room
            section.users++;
            load(level, section, commands);
        } else {
            section.users++;
        }
        return section;
    }

    void release(Section section) {
        section.users--;
        released = true;
    }

    /** Loads one there was no room for before. */
    void retry(Level level, Section section, CommandList commands) {
        load(level, section, commands);
    }

    void refresh(Level level, CommandList commands) {
        long now = field.version(level);
        if (now == version) return;
        version = now;
        dropUnused();
        for (var section : sections.values()) {
            var stamp = stamp(level, section.key);
            if (!stamp.equals(section.stamp)) load(level, section, commands);
        }
    }

    private void dropUnused() {
        released = false;
        sections.values().removeIf(section -> {
            if (section.users > 0) return false;
            vacate(section);
            return true;
        });
    }

    private void vacate(Section section) {
        if (section.slot > 0) free.add(section.slot - 1);
        section.slot = 0;
    }

    private Object stamp(Level level, long key) {
        return field.stamp(level, SectionPos.x(key), SectionPos.y(key), SectionPos.z(key));
    }

    private void load(Level level, Section section, CommandList commands) {
        section.stamp = stamp(level, section.key);
        field.fill(level, SectionPos.x(section.key), SectionPos.y(section.key), SectionPos.z(section.key), scratch);
        boolean uniform = true;
        for (int i = 1; i < scratch.length && uniform; i++) {
            uniform = scratch[i] == scratch[0];
        }
        int slotBefore = section.slot, valueBefore = section.value;
        section.value = scratch[0];
        if (uniform) {
            vacate(section);
        } else {
            if (section.slot <= 0) section.slot = allocate(commands);
            if (section.slot > 0) {
                var data = ByteBuffer.allocateDirect(scratch.length * 4).order(ByteOrder.nativeOrder());
                data.asIntBuffer().put(scratch);
                commands.upload(pool.slice(bytes(section.slot - 1), data.capacity()), data);
            }
        }
        if (section.slot != slotBefore || section.value != valueBefore) revision++;
    }

    /** What to keep as {@link Section#slot}. */
    private int allocate(CommandList commands) {
        if (free.isEmpty() && used == slots) dropUnused();
        if (isFull()) return -1;
        if (!free.isEmpty()) return free.removeInt(free.size() - 1) + 1;
        if (used == slots) {
            var grown = device.createBuffer("vfx sections", bytes(slots * 2));
            commands.copy(pool.all(), grown.slice(0, pool.size()));
            commands.closeAfter(pool);
            pool = grown;
            slots *= 2;
        }
        return ++used;
    }
}
