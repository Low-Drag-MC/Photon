package com.lowdragmc.photon.client.vfx.cache;

import com.lowdragmc.photon.client.vfx.cache.TrackWriter.Rows;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntHeapPriorityQueue;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.Arrays;
import java.util.Comparator;
import java.util.stream.IntStream;

/**
 * Makes a loop of something that never repeats. Shown are those born within one stretch of time as long as the loop.
 * What is left of them after it has to be recorded as well: it is laid over the beginning, where a loop that has been
 * going on for a while would have it.
 */
final class LoopMerge {
    private final TrackWriter recorded;
    private final int length;
    /** The first frame each particle is in. */
    private final Int2IntOpenHashMap births = new Int2IntOpenHashMap();
    /** Those that did not die while it was recorded: they go through the loop once and jump back. */
    private final IntOpenHashSet staying = new IntOpenHashSet();

    /** @param recorded with the particles' ids as their keys, longer than {@code length} */
    LoopMerge(TrackWriter recorded, int length) {
        this.recorded = recorded;
        this.length = length;
        for (int frame = 0; frame < recorded.frames(); frame++) {
            for (long key : recorded.keys(frame)) births.putIfAbsent((int) key, frame);
        }
        for (long key : recorded.keys(recorded.frames() - 1)) staying.add((int) key);
    }

    private boolean isShown(int id) {
        int birth = births.get(id);
        return birth > 0 && birth <= length;
    }

    /** How many will be seen to jump. */
    int jumping() {
        return (int) staying.intStream().filter(id -> births.get(id) <= length).count();
    }

    /**
     * Null when it has no room.
     *
     * @param idAt     where among a row's values its id is, -1 when that is not recorded
     * @param inOrder  whether ids have to go up from the oldest to the youngest; a particle has another one then after
     *                 every time round, and otherwise always the same
     * @param capacity slots there are; what finds none is left out
     */
    TrackWriter merge(int idAt, boolean inOrder, int capacity) {
        int first = births.int2IntEntrySet().stream().mapToInt(entry -> isShown(entry.getIntKey()) ? entry.getIntKey() : Integer.MAX_VALUE).min().orElse(0);
        int last = births.int2IntEntrySet().stream().mapToInt(entry -> isShown(entry.getIntKey()) ? entry.getIntKey() : Integer.MIN_VALUE).max().orElse(0);
        int perLoop = Math.max(last - first + 1, 0), loops = (recorded.frames() - 1) / length;
        var merged = new TrackWriter(recorded.layout());
        var slots = new Slots(capacity);
        int components = recorded.layout().components();
        for (int frame = 0; frame < length; frame++) {
            var parts = new Rows[loops + 1];
            int most = 0;
            for (int loop = 0; loop <= loops && frame + loop * length < recorded.frames(); loop++) {
                parts[loop] = recorded.read(frame + loop * length);
                most += parts[loop].count();
            }
            var keys = new long[most];
            var values = new int[most * components];
            int count = 0;
            for (int loop = loops; loop >= 0; loop--) {
                var part = parts[loop];
                if (part == null) continue;
                var byAge = IntStream.range(0, part.count()).boxed().sorted(Comparator.comparingLong(row -> part.keys()[row])).toList();
                for (int row : byAge) {
                    int id = (int) part.keys()[row];
                    if (staying.contains(id) ? loop > 0 : !isShown(id)) continue;
                    System.arraycopy(part.values(), row * components, values, count * components, components);
                    if (idAt >= 0 && inOrder) values[count * components + idAt] = id + (loops - loop) * perLoop;
                    keys[count++] = key(id, loop);
                }
            }
            if (!merged.add(slots.give(Arrays.copyOf(keys, count), values, components))) return null;
        }
        merged.close(key -> key((int) key, (int) (key >>> 32) + 1));
        return merged;
    }

    private static long key(int id, int loop) {
        return (long) loop << 32 | id & 0xFFFFFFFFL;
    }

    /** Hands out slots that stay the same from frame to frame, the lowest first. */
    private static final class Slots {
        private final IntHeapPriorityQueue free = new IntHeapPriorityQueue();
        private final int capacity;
        private int used;
        private Long2IntOpenHashMap taken = new Long2IntOpenHashMap();
        /** Those that came when there was none left: they do not turn up later on either. */
        private LongOpenHashSet refused = new LongOpenHashSet();

        private Slots(int capacity) {
            this.capacity = capacity;
        }

        Rows give(long[] keys, int[] values, int components) {
            var now = new Long2IntOpenHashMap(keys.length);
            var refusedNow = new LongOpenHashSet();
            for (long key : keys) {
                if (taken.containsKey(key)) now.put(key, taken.get(key));
            }
            taken.long2IntEntrySet().forEach(entry -> {
                if (!now.containsKey(entry.getLongKey())) free.enqueue(entry.getIntValue());
            });
            var kept = new long[keys.length];
            var slots = new int[keys.length];
            int count = 0;
            for (int row = 0; row < keys.length; row++) {
                long key = keys[row];
                if (!now.containsKey(key)) {
                    if (refused.contains(key) || free.isEmpty() && used == capacity) {
                        refusedNow.add(key);
                        continue;
                    }
                    now.put(key, free.isEmpty() ? used++ : free.dequeueInt());
                }
                System.arraycopy(values, row * components, values, count * components, components);
                kept[count] = key;
                slots[count++] = now.get(key);
            }
            taken = now;
            refused = refusedNow;
            return new Rows(Arrays.copyOf(kept, count), Arrays.copyOf(slots, count), Arrays.copyOf(values, count * components));
        }
    }
}
