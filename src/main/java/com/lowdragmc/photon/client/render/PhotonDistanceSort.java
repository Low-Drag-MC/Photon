package com.lowdragmc.photon.client.render;

import java.util.Arrays;

/**
 * Far-to-near index sort for Photon's translucent geometry — used by both sort paths: the CPU bake's
 * per-quad reorder ({@code Emitter.sortQuads}) and the instanced path's per-record permutation
 * ({@code Emitter.instanceDrawOrder}).
 * <p>
 * Replaces {@code VertexSorting.byDistance}, which sorts an {@code int[]} through a fastutil
 * {@code mergeSort} with a lambda comparator — measured 1.9–2.9x slower than sorting packed keys as
 * primitives, plus four throwaway arrays per call. Here the key and the index ride in one {@code long}
 * and the scratch arrays are reused.
 * <p>
 * <b>The ordering is identical to the stable {@code VertexSorting.byDistance}</b>, ties included:
 * {@code Arrays.sort} is not stable, but the complemented index in the low word makes the total order
 * unambiguous, and reading the result back-to-front yields key-descending with index-ASCENDING within
 * each group of equal keys — exactly what the stable mergeSort produced. {@code PhotonDistanceSortTest}
 * asserts that against the fastutil implementation over duplicate-heavy inputs.
 * <p>
 * <b>Keys must be non-negative</b> (they are squared distances). Raw float bits are monotonic as a
 * signed int only for non-negative values; {@code -0.0f} and the infinities/NaN still order the same
 * way {@code Float.compare} does, but a strictly negative key would sort backwards.
 * <p>
 * The scratch arrays are the calling thread's own (the bake runs on workers too, {@code PhotonBakeWork}). A returned
 * order array is valid until the thread's next {@link #farToNear} or {@link #nearToFar} call.
 */
public final class PhotonDistanceSort {

    private static final class Scratch {
        float[] keys = new float[0];
        long[] packed = new long[0];
        int[] order = new int[0];
    }

    private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

    private PhotonDistanceSort() {
    }

    /**
     * Scratch to write the elements' SQUARED distances into, at indices {@code [0, count)}. Pair each
     * call with exactly one sort of them before asking for keys again.
     */
    public static float[] keys(int count) {
        var scratch = SCRATCH.get();
        if (scratch.keys.length < count) {
            scratch.keys = new float[Math.max(count, scratch.keys.length * 2)];
        }
        return scratch.keys;
    }

    /**
     * The far-to-near order over the first {@code count} entries of {@link #keys(int)}: element
     * {@code order[i]} is the i-th to draw. The array may be LONGER than {@code count} (it is reused) —
     * read only {@code [0, count)}.
     */
    public static int[] farToNear(int count) {
        var scratch = SCRATCH.get();
        if (scratch.packed.length < count) {
            scratch.packed = new long[Math.max(count, scratch.packed.length * 2)];
        }
        var distances = scratch.keys;
        var sortable = scratch.packed;
        for (int i = 0; i < count; i++) {
            sortable[i] = ((long) Float.floatToRawIntBits(distances[i]) << 32) | (0xFFFFFFFFL - i);
        }
        Arrays.sort(sortable, 0, count);
        if (scratch.order.length < count) {
            scratch.order = new int[Math.max(count, scratch.order.length * 2)];
        }
        var result = scratch.order;
        for (int i = 0; i < count; i++) {
            result[i] = (int) (0xFFFFFFFFL - (sortable[count - 1 - i] & 0xFFFFFFFFL));
        }
        return result;
    }

    /**
     * The near-to-far order over the same keys — the {@code *_REVERSE} sort modes ({@code SortMode.nearestFirst}).
     * Equal keys keep their index order here too, so it is the stable ascending sort.
     */
    public static int[] nearToFar(int count) {
        var scratch = SCRATCH.get();
        if (scratch.packed.length < count) {
            scratch.packed = new long[Math.max(count, scratch.packed.length * 2)];
        }
        var distances = scratch.keys;
        var sortable = scratch.packed;
        for (int i = 0; i < count; i++) {
            sortable[i] = ((long) Float.floatToRawIntBits(distances[i]) << 32) | i;
        }
        Arrays.sort(sortable, 0, count);
        if (scratch.order.length < count) {
            scratch.order = new int[Math.max(count, scratch.order.length * 2)];
        }
        var result = scratch.order;
        for (int i = 0; i < count; i++) {
            result[i] = (int) (sortable[i] & 0xFFFFFFFFL);
        }
        return result;
    }

    /** {@link #farToNear}, or {@link #nearToFar} when the nearest draws first. */
    public static int[] order(int count, boolean nearestFirst) {
        return nearestFirst ? nearToFar(count) : farToNear(count);
    }
}
