package com.lowdragmc.photon.client.vfx.data.world;

import com.lowdragmc.photon.client.collision.BlockShape;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.gpu.GpuSlice;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

/**
 * Every block shape some section uses, once. A shape is known by the word it starts at: how many boxes it has, then
 * three words for each. Word 0 is a shape without any, word {@link #FULL} a whole block.
 */
final class BlockShapeTable {
    static final int FULL = 1;
    /** What the 16 bits of a coordinate count: 1/32768 of a block keeps every power of two exact. */
    private static final double UNIT = 32768;
    private static final int LAST = 0xFFFFF;

    private record Boxes(double[] values) {
        @Override
        public boolean equals(Object other) {
            return other instanceof Boxes boxes && Arrays.equals(values, boxes.values);
        }

        @Override
        public int hashCode() {
            return Arrays.hashCode(values);
        }
    }

    @Nullable
    private static BlockShapeTable instance;

    private final GpuDevice device;
    private final Map<Boxes, Integer> known = new HashMap<>();
    private final Map<Integer, double[]> boxes = new HashMap<>();
    private final Reference2IntOpenHashMap<BlockShape> byShape = new Reference2IntOpenHashMap<>();
    private final IntArrayList words = new IntArrayList();
    private GpuBuffer buffer;
    private int uploaded;

    private BlockShapeTable(GpuDevice device) {
        this.device = device;
        byShape.defaultReturnValue(-1);
        buffer = device.createBuffer("vfx block shapes", 16384);
        words.add(0);
        known.put(new Boxes(new double[0]), 0);
        boxes.put(0, new double[0]);
        of(BlockShape.FULL.boxes);
    }

    static BlockShapeTable get() {
        if (instance == null) instance = new BlockShapeTable(Objects.requireNonNull(GpuDevice.get()));
        return instance;
    }

    GpuSlice buffer() {
        return buffer.all();
    }

    int of(BlockShape shape) {
        int at = byShape.getInt(shape);
        if (at < 0) {
            at = of(clip(shape.boxes, 0));
            byShape.put(shape, at);
        }
        return at;
    }

    int of(double[] shape) {
        var at = known.get(new Boxes(shape));
        if (at != null) return at;
        // full: better one block too many to walk through than all of them wrong
        if (words.size() + 1 + shape.length / 2 > LAST) return 0;
        int start = words.size();
        words.add(shape.length / 6);
        for (int i = 0; i < shape.length; i += 6) {
            for (int c = 0; c < 6; c += 2) {
                words.add(Mth.clamp((int) Math.round(shape[i + c] * UNIT), 0, 0xFFFF)
                        | Mth.clamp((int) Math.round(shape[i + c + 1] * UNIT), 0, 0xFFFF) << 16);
            }
        }
        known.put(new Boxes(shape), start);
        boxes.put(start, shape);
        return start;
    }

    /** The shape at {@code word} and {@code more} in one. */
    int join(int word, double[] more) {
        if (word == FULL) return word;
        var before = boxes.get(word);
        var all = Arrays.copyOf(before, before.length + more.length);
        System.arraycopy(more, 0, all, before.length, more.length);
        return of(all);
    }

    /** The part of a shape that is in the cell {@code up} above its own, as that cell sees it. */
    static double[] clip(double[] shape, int up) {
        var out = new double[shape.length];
        int length = 0;
        for (int i = 0; i < shape.length; i += 6) {
            double x0 = Math.max(shape[i], 0), y0 = Math.max(shape[i + 1] - up, 0), z0 = Math.max(shape[i + 2], 0);
            double x1 = Math.min(shape[i + 3], 1), y1 = Math.min(shape[i + 4] - up, 1), z1 = Math.min(shape[i + 5], 1);
            if (x0 >= x1 || y0 >= y1 || z0 >= z1) continue;
            out[length++] = x0;
            out[length++] = y0;
            out[length++] = z0;
            out[length++] = x1;
            out[length++] = y1;
            out[length++] = z1;
        }
        return Arrays.copyOf(out, length);
    }

    void upload(CommandList commands) {
        if (uploaded == words.size()) return;
        if (words.size() * 4L > buffer.size()) {
            commands.closeAfter(buffer);
            buffer = device.createBuffer("vfx block shapes", Math.max(words.size() * 4L, buffer.size() * 2));
            uploaded = 0;
        }
        var data = ByteBuffer.allocateDirect((words.size() - uploaded) * 4).order(ByteOrder.nativeOrder());
        data.asIntBuffer().put(words.elements(), uploaded, words.size() - uploaded);
        commands.upload(buffer.slice(uploaded * 4L, data.capacity()), data);
        uploaded = words.size();
    }
}
