package com.lowdragmc.photon.client.vfx.cache;

import com.lowdragmc.photon.client.vfx.cache.SimulationCache.Frame;
import com.lowdragmc.photon.client.vfx.cache.SimulationCache.Track;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.LongUnaryOperator;

/** Puts frames together into a {@link Track}. */
final class TrackWriter {
    /** Beyond this a value would only take the room of the others. */
    private static final float FARTHEST = 1e30f;
    private static final int STEPS = 0xFFFF;

    /**
     * The particles of one frame.
     *
     * @param keys   the same for the same particle in every frame
     * @param values {@link RowLayout#components} each: those that are not exact first, as the bits of floats
     */
    record Rows(long[] keys, int[] slots, int[] values) {
        int count() {
            return keys.length;
        }
    }

    private final RowLayout layout;
    private final List<Frame> frames = new ArrayList<>();
    private final List<long[]> keys = new ArrayList<>();
    private int[] words = new int[1024];
    private int size;

    TrackWriter(RowLayout layout) {
        this.layout = layout;
    }

    RowLayout layout() {
        return layout;
    }

    int frames() {
        return frames.size();
    }

    long[] keys(int frame) {
        return keys.get(frame);
    }

    int words() {
        return size;
    }

    /** False when it has no room for that. */
    boolean add(Rows rows) {
        int count = rows.count();
        long end = size + layout.frameWords(count);
        if (end > SimulationCache.MOST_WORDS) return false;
        if (end > words.length) words = Arrays.copyOf(words, (int) Math.min(SimulationCache.MOST_WORDS, Math.max(end, words.length * 2L)));
        int start = size, first = start + layout.rangeWords(), components = layout.components(), halves = layout.halves();
        for (int row = 0; row < count; row++) {
            int at = first + row * layout.rowWords();
            words[at] = rows.slots[row];
            words[at + 1] = RowLayout.NONE;
            System.arraycopy(rows.values, row * components + halves, words, at + RowLayout.HEADER + layout.halfWords(), layout.exacts());
        }
        for (int i = 0; i < halves; i++) {
            float least = Float.POSITIVE_INFINITY, most = Float.NEGATIVE_INFINITY;
            for (int row = 0; row < count; row++) {
                float value = tamed(rows.values[row * components + i]);
                least = Math.min(least, value);
                most = Math.max(most, value);
            }
            if (count == 0) least = most = 0;
            float step = (float) (((double) most - least) / STEPS);
            words[start + i * 2] = Float.floatToRawIntBits(least);
            words[start + i * 2 + 1] = Float.floatToRawIntBits(step);
            if (step == 0) continue;
            for (int row = 0; row < count; row++) {
                long steps = Math.round(((double) tamed(rows.values[row * components + i]) - least) / step);
                words[first + row * layout.rowWords() + RowLayout.HEADER + i / 2] |= (int) Math.min(steps, STEPS) << i % 2 * 16;
            }
        }
        if (!frames.isEmpty()) link(frames.size() - 1, rows.keys, LongUnaryOperator.identity());
        frames.add(new Frame(start, count));
        keys.add(rows.keys);
        size = (int) end;
        return true;
    }

    private static float tamed(int bits) {
        float value = Float.intBitsToFloat(bits);
        return Float.isNaN(value) ? 0 : Math.max(-FARTHEST, Math.min(FARTHEST, value));
    }

    /** Tells the rows of a frame where their particles are among {@code after}. */
    private void link(int frame, long[] after, LongUnaryOperator keyAfter) {
        var places = new Long2IntOpenHashMap(after.length);
        places.defaultReturnValue(RowLayout.NONE);
        for (int row = 0; row < after.length; row++) places.put(after[row], row);
        int at = frames.get(frame).start() + layout.rangeWords() + 1;
        for (long key : keys.get(frame)) {
            words[at] = places.get(keyAfter.applyAsLong(key));
            at += layout.rowWords();
        }
    }

    /** Has the last frame go on with the first. */
    void close(LongUnaryOperator keyAfter) {
        if (!frames.isEmpty()) link(frames.size() - 1, keys.getFirst(), keyAfter);
    }

    /** As it comes out: what is not exact is no longer quite what went in. */
    Rows read(int frame) {
        var place = frames.get(frame);
        int count = place.rows(), components = layout.components(), halves = layout.halves();
        var slots = new int[count];
        var values = new int[count * components];
        for (int row = 0; row < count; row++) {
            int at = place.start() + layout.rangeWords() + row * layout.rowWords();
            slots[row] = words[at];
            for (int i = 0; i < halves; i++) {
                values[row * components + i] = Float.floatToRawIntBits(half(words, layout, place, row, i));
            }
            System.arraycopy(words, at + RowLayout.HEADER + layout.halfWords(), values, row * components + halves, layout.exacts());
        }
        return new Rows(keys.get(frame), slots, values);
    }

    static float half(int[] words, RowLayout layout, Frame frame, int row, int i) {
        int range = frame.start() + i * 2;
        int word = words[frame.start() + layout.rangeWords() + row * layout.rowWords() + RowLayout.HEADER + i / 2];
        return Float.intBitsToFloat(words[range]) + Float.intBitsToFloat(words[range + 1]) * (word >>> i % 2 * 16 & STEPS);
    }

    Track finish(UUID system) {
        float longest = 0;
        for (var frame : frames) {
            if (frame.rows() == 0) continue;
            int range = frame.start();
            longest = Math.max(longest, Float.intBitsToFloat(words[range]) + Float.intBitsToFloat(words[range + 1]) * STEPS);
        }
        return new Track(system, layout, List.copyOf(frames), Arrays.copyOf(words, size), longest);
    }
}
