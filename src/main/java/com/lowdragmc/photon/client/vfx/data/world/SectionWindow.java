package com.lowdragmc.photon.client.vfx.data.world;

import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.gpu.GpuSlice;
import java.lang.ref.WeakReference;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.BitSet;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * The sections around one effect, which its kernels find by where they are. Those next to it are there from the start,
 * others once a kernel has asked for them, two or three frames later.
 */
final class SectionWindow implements AutoCloseable {
    /** Sections along each side. */
    static final int SIDE = 16;
    static final int COUNT = SIDE * SIDE * SIDE;
    static final int WANTED_WORDS = COUNT / 32;
    /** Not loaded, in place of a slot. */
    private static final int UNKNOWN = -1;
    /** Blocks around the effect that are loaded without being asked for. */
    private static final int CLOSE = 16;
    private static final int MOST_PER_FRAME = 32;
    private static final int[] NOTHING_WANTED = new int[WANTED_WORDS];

    private final SectionField field;
    private final GpuBuffer buffer;
    private final GpuBuffer empty;
    private final SectionCache.Section[] sections = new SectionCache.Section[COUNT];
    private int[] grid = new int[COUNT * 2];
    @Nullable
    private SectionCache cache;
    private int x, y, z;
    private int revision;
    private boolean uploaded;
    private WeakReference<CommandList> latest = new WeakReference<>(null);
    /** Counts how often the window has moved: what was asked for before that means another place. */
    private int place;
    private BitSet wanted = new BitSet();
    private boolean asking;

    SectionWindow(SectionField field, GpuDevice device) {
        this.field = field;
        this.buffer = device.createBuffer("vfx section window", (WANTED_WORDS + COUNT * 2) * 4L);
        this.empty = device.createBuffer("vfx no sections", 16);
    }

    GpuSlice window() {
        return buffer.all();
    }

    GpuSlice pool() {
        return cache == null ? empty.all() : cache.pool().all();
    }

    /** What takes a position from the effect's origin to one from the window's corner. */
    Vector3f offset(Vector3d origin) {
        return new Vector3f((float) (origin.x - x * 16.0), (float) (origin.y - y * 16.0), (float) (origin.z - z * 16.0));
    }

    /** Once per list of commands, or more often when the effect gets around. */
    void update(@Nullable Level level, Vector3d place, CommandList commands) {
        var cache = level == null ? null : SectionCache.of(level, field);
        int x = corner(place.x), y = corner(place.y), z = corner(place.z);
        boolean moved = !uploaded || cache != this.cache || x != this.x || y != this.y || z != this.z;
        if (!moved && latest.get() == commands) return;
        boolean first = latest.get() != commands;
        latest = new WeakReference<>(commands);
        if (cache != null) cache.refresh(level, commands);
        if (moved) move(cache, x, y, z);
        if (cache != null) load(cache, level, place, commands);
        if (moved || cache != null && cache.revision() != revision) upload(commands, moved);
        if (cache != null) {
            revision = cache.revision();
            if (first && !asking) ask(commands);
        }
    }

    private static int corner(double place) {
        return Mth.floor(place / 16 + 0.5) - SIDE / 2;
    }

    private void move(@Nullable SectionCache cache, int x, int y, int z) {
        var before = sections.clone();
        Arrays.fill(sections, null);
        for (int i = 0; i < COUNT; i++) {
            var section = before[i];
            if (section == null) continue;
            int sx = SectionPos.x(section.key) - x, sy = SectionPos.y(section.key) - y, sz = SectionPos.z(section.key) - z;
            if (cache == this.cache && inside(sx) && inside(sy) && inside(sz)) {
                sections[index(sx, sy, sz)] = section;
            } else if (this.cache != null) {
                this.cache.release(section);
            }
        }
        this.cache = cache;
        this.x = x;
        this.y = y;
        this.z = z;
        place++;
        wanted.clear();
    }

    private static boolean inside(int i) {
        return i >= 0 && i < SIDE;
    }

    private static int index(int x, int y, int z) {
        return (y * SIDE + z) * SIDE + x;
    }

    private void load(SectionCache cache, Level level, Vector3d place, CommandList commands) {
        for (int sy = near(place.y - CLOSE); sy <= near(place.y + CLOSE); sy++) {
            for (int sz = near(place.z - CLOSE); sz <= near(place.z + CLOSE); sz++) {
                for (int sx = near(place.x - CLOSE); sx <= near(place.x + CLOSE); sx++) {
                    load(cache, level, index(sx - x, sy - y, sz - z), commands);
                }
            }
        }
        int left = MOST_PER_FRAME;
        for (int i = wanted.nextSetBit(0); i >= 0 && left > 0; i = wanted.nextSetBit(i + 1)) {
            wanted.clear(i);
            if (load(cache, level, i, commands)) left--;
        }
    }

    private static int near(double at) {
        return Mth.floor(at) >> 4;
    }

    private boolean load(SectionCache cache, Level level, int index, CommandList commands) {
        if (sections[index] != null) {
            if (sections[index].slot >= 0 || cache.isFull()) return false;
            cache.retry(level, sections[index], commands);
            return true;
        }
        int sx = index % SIDE, sz = index / SIDE % SIDE, sy = index / (SIDE * SIDE);
        sections[index] = cache.acquire(level, SectionPos.asLong(x + sx, y + sy, z + sz), commands);
        // known or not, the grid has to say something else now
        revision--;
        return true;
    }

    private void upload(CommandList commands, boolean moved) {
        var next = new int[COUNT * 2];
        for (int i = 0; i < COUNT; i++) {
            var section = sections[i];
            next[i * 2] = section != null ? section.slot : cache == null ? 0 : UNKNOWN;
            next[i * 2 + 1] = section != null ? section.value : 0;
        }
        if (moved) commands.upload(buffer.slice(0, WANTED_WORDS * 4), bytes(NOTHING_WANTED));
        if (!uploaded || !Arrays.equals(next, grid)) {
            commands.upload(buffer.slice(WANTED_WORDS * 4, next.length * 4L), bytes(next));
        }
        grid = next;
        uploaded = true;
    }

    private static ByteBuffer bytes(int[] words) {
        var bytes = ByteBuffer.allocateDirect(words.length * 4).order(ByteOrder.nativeOrder());
        bytes.asIntBuffer().put(words);
        return bytes;
    }

    /** Looks at what the kernels of the frames before missed. */
    private void ask(CommandList commands) {
        asking = true;
        int asked = place;
        commands.readbackLast(buffer.slice(0, WANTED_WORDS * 4), answer -> {
            asking = false;
            if (asked != place) return;
            for (int i = 0; i < COUNT; i++) {
                if ((answer.getInt((i >> 5) * 4) >>> (i & 31) & 1) != 0 && (sections[i] == null || sections[i].slot < 0)) wanted.set(i);
            }
        });
    }

    @Override
    public void close() {
        if (cache != null && !cache.isClosed()) {
            for (var section : sections) {
                if (section != null) cache.release(section);
            }
        }
        cache = null;
        buffer.close();
        empty.close();
    }
}
