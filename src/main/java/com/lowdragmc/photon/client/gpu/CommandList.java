package com.lowdragmc.photon.client.gpu;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.jetbrains.annotations.Nullable;

/**
 * GPU work in the order it has to appear to run in. Commands that touch nothing in common may run side by side: a
 * backend puts a barrier in front of a command only when that one reads or overwrites what an earlier one left
 * unsynchronised ({@link HazardTracker}). Record the same stage of many systems together and they share one barrier.
 */
public final class CommandList {

    public sealed interface Command permits Dispatch, Upload, Fill, Copy, Readback {
    }

    public record Storage(int binding, GpuSlice slice, GpuAccess access) {
    }

    public record Sampled(int slot, GpuTexture texture) {
    }

    /** A range of {@link #uniformData()} bound as a uniform block. */
    public record Uniform(int binding, int offset, int size) {
    }

    /** @param indirect three uints with the group counts; null to use {@code x, y, z} */
    public record Dispatch(ComputePipeline pipeline, List<Storage> storages, List<Uniform> uniforms,
                           List<Sampled> textures, int x, int y, int z, @Nullable GpuSlice indirect) implements Command {
    }

    public record Upload(GpuSlice target, ByteBuffer data) implements Command {
    }

    /** Sets every 32-bit word of the range. */
    public record Fill(GpuSlice target, int word) implements Command {
    }

    public record Copy(GpuSlice source, GpuSlice target) implements Command {
    }

    public record Readback(GpuSlice source, Consumer<ByteBuffer> receiver) implements Command {
    }

    private final int uniformAlignment;
    private final List<Command> commands = new ArrayList<>();
    private final List<Readback> last = new ArrayList<>(0);
    private final List<AutoCloseable> leftovers = new ArrayList<>(0);
    private ByteBuffer uniforms = ByteBuffer.allocateDirect(4096).order(ByteOrder.nativeOrder());

    public CommandList(GpuDevice device) {
        this(device.limits().uniformAlignment());
    }

    CommandList(int uniformAlignment) {
        this.uniformAlignment = Math.max(16, uniformAlignment);
    }

    public List<Command> commands() {
        return commands;
    }

    public boolean isEmpty() {
        return commands.isEmpty() && last.isEmpty();
    }

    /** Everything written through {@link #uniforms}, ready to read from 0 on. */
    public ByteBuffer uniformData() {
        return uniforms.duplicate().order(ByteOrder.nativeOrder()).flip();
    }

    /**
     * Room for a uniform block that lives as long as this list. {@code writer} gets the buffer and the offset the
     * block starts at, to fill with absolute puts; the range is zeroed.
     */
    public UniformRange uniforms(int size, UniformWriter writer) {
        int start = (uniforms.position() + uniformAlignment - 1) / uniformAlignment * uniformAlignment;
        int end = start + size;
        if (end > uniforms.capacity()) {
            var grown = ByteBuffer.allocateDirect(Math.max(end, uniforms.capacity() * 2)).order(ByteOrder.nativeOrder());
            uniforms.flip();
            grown.put(uniforms);
            uniforms = grown;
        }
        for (int i = uniforms.position(); i < end; i++) {
            uniforms.put(i, (byte) 0);
        }
        uniforms.position(end);
        writer.write(uniforms, start);
        return new UniformRange(start, size);
    }

    public record UniformRange(int offset, int size) {
    }

    @FunctionalInterface
    public interface UniformWriter {
        void write(ByteBuffer buffer, int base);
    }

    /** {@link #readback} of what is there once everything in the list, also what is still to come, is done. */
    public void readbackLast(GpuSlice source, Consumer<ByteBuffer> receiver) {
        last.add(new Readback(source, receiver));
    }

    /** What {@link #readbackLast} was given, to run after {@link #commands()}. */
    public List<Readback> lastReadbacks() {
        return last;
    }

    /** Closes {@code resource} once nothing in this list needs it any more. */
    public void closeAfter(AutoCloseable resource) {
        leftovers.add(resource);
    }

    /** What {@link #closeAfter} was given, for the device to close. */
    public List<AutoCloseable> leftovers() {
        return leftovers;
    }

    public DispatchBuilder kernel(ComputePipeline pipeline) {
        return new DispatchBuilder(pipeline);
    }

    /** {@code data} is copied. */
    public void upload(GpuSlice target, ByteBuffer data) {
        if (data.remaining() > target.size()) throw new IllegalArgumentException("Upload larger than its target");
        var copy = ByteBuffer.allocateDirect(data.remaining()).order(ByteOrder.nativeOrder());
        copy.put(data.duplicate()).flip();
        commands.add(new Upload(target, copy));
    }

    public void fill(GpuSlice target, int word) {
        commands.add(new Fill(target, word));
    }

    public void copy(GpuSlice source, GpuSlice target) {
        commands.add(new Copy(source, target));
    }

    /**
     * Hands a copy of {@code source} to {@code receiver} a few frames later, on the render thread, without waiting for
     * the GPU. The buffer it gets is only valid during the call.
     */
    public void readback(GpuSlice source, Consumer<ByteBuffer> receiver) {
        commands.add(new Readback(source, receiver));
    }

    public final class DispatchBuilder {
        private final ComputePipeline pipeline;
        private final List<Storage> storages = new ArrayList<>();
        private final List<Uniform> uniforms = new ArrayList<>(2);
        private final List<Sampled> textures = new ArrayList<>(0);

        private DispatchBuilder(ComputePipeline pipeline) {
            this.pipeline = pipeline;
        }

        public DispatchBuilder storage(int binding, GpuSlice slice, GpuAccess access) {
            storages.add(new Storage(binding, slice, access));
            return this;
        }

        public DispatchBuilder uniform(int binding, UniformRange range) {
            if (range.size > 0) uniforms.add(new Uniform(binding, range.offset, range.size));
            return this;
        }

        public DispatchBuilder texture(int slot, GpuTexture texture) {
            textures.add(new Sampled(slot, texture));
            return this;
        }

        public void dispatch(int x) {
            if (x > 0) commands.add(new Dispatch(pipeline, storages, uniforms, textures, x, 1, 1, null));
        }

        /** Group counts from three uints on the GPU. */
        public void dispatchIndirect(GpuSlice arguments) {
            commands.add(new Dispatch(pipeline, storages, uniforms, textures, 0, 0, 0, arguments));
        }
    }
}
