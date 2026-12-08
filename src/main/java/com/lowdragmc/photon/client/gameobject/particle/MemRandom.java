package com.lowdragmc.photon.client.gameobject.particle;

import java.util.Arrays;
import java.util.Objects;
import java.util.function.Function;

/**
 * The random values a particle or emitter remembers per key, each drawn once. Keys match as a map's do, by
 * {@code equals}. A handful of keys in two small arrays instead of a hash map's node and boxed value per key: a
 * particle with four random modules keeps a quarter of the memory. Reads take no lock; the first draw of a key
 * appends under one.
 */
public final class MemRandom {
    private record Table(Object[] keys, float[] values) {
    }

    private static final Table EMPTY = new Table(new Object[0], new float[0]);

    private volatile Table table = EMPTY;

    /** The value kept for {@code key}, or NaN when there is none yet. */
    public float get(Object key) {
        var t = table;
        var keys = t.keys;
        for (int i = 0; i < keys.length; i++) {
            if (keys[i] == key) return t.values[i];
        }
        for (int i = 0; i < keys.length; i++) {
            if (keys[i].equals(key)) return t.values[i];
        }
        return Float.NaN;
    }

    /** The value kept for {@code key}, drawing it with {@code draw} if there is none, once even when raced. */
    public synchronized float computeIfAbsent(Object key, Function<Object, Float> draw) {
        Objects.requireNonNull(key);
        var t = table;
        var keys = t.keys;
        for (int i = 0; i < keys.length; i++) {
            if (keys[i].equals(key)) return t.values[i];
        }
        float value = draw.apply(key);
        int size = keys.length;
        var nextKeys = Arrays.copyOf(keys, size + 1);
        var nextValues = Arrays.copyOf(t.values, size + 1);
        nextKeys[size] = key;
        nextValues[size] = value;
        table = new Table(nextKeys, nextValues);
        return value;
    }

    public synchronized void clear() {
        table = EMPTY;
    }

    public int size() {
        return table.keys.length;
    }
}
