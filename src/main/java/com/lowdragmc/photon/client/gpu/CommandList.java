package com.lowdragmc.photon.client.gpu;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.LongConsumer;
import org.jetbrains.annotations.Nullable;

/**
 * GPU work in the order it has to appear to run in. A barrier goes only in front of a command that needs one
 * ({@link HazardTracker}): record the same stage of many systems together and they share it.
 */
public final class CommandList {

    public sealed interface Command permits Dispatch, Upload, Fill, Copy, Readback, Timestamp {
    }

    public record Storage(int binding, GpuSlice slice, GpuAccess access) {
    }

    /** @param volume what the texture is of, if kernels write to it; null for one that stays as it is */
    public record Sampled(int slot, GpuTexture texture, @Nullable GpuVolume volume) {
    }

    public record Image(int unit, GpuVolume volume, GpuAccess access) {
    }

    public record Uniform(int binding, int offset, int size) {
    }

    /** @param indirect three uints with the group counts; null to use {@code x, y, z} */
    public record Dispatch(ComputePipeline pipeline, List<Storage> storages, List<Uniform> uniforms,
                           List<Sampled> textures, List<Image> images, int x, int y, int z, @Nullable GpuSlice indirect) implements Command {
    }

    public record Upload(GpuSlice target, ByteBuffer data) implements Command {
    }

    public record Fill(GpuSlice target, int word) implements Command {
    }

    public record Copy(GpuSlice source, GpuSlice target) implements Command {
    }

    public record Readback(GpuSlice source, Consumer<ByteBuffer> receiver) implements Command {
    }

    public record Timestamp(LongConsumer receiver) implements Command {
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

    public ByteBuffer uniformData() {
        return uniforms.duplicate().order(ByteOrder.nativeOrder()).flip();
    }

    /** Lives as long as this list. {@code writer} fills the zeroed block by absolute puts from the offset it gets. */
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

    public List<Readback> lastReadbacks() {
        return last;
    }

    /** Closes {@code resource} once nothing in this list needs it any more. */
    public void closeAfter(AutoCloseable resource) {
        leftovers.add(resource);
    }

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
     * Hands a copy of {@code source} to {@code receiver} a few frames later, on the render thread. The buffer it
     * gets is only valid during the call.
     */
    public void readback(GpuSlice source, Consumer<ByteBuffer> receiver) {
        commands.add(new Readback(source, receiver));
    }

    /** Tells {@code receiver} a few frames later when the GPU was done with everything before this, in nanoseconds. */
    public void timestamp(LongConsumer receiver) {
        commands.add(new Timestamp(receiver));
    }

    public final class DispatchBuilder {
        private final ComputePipeline pipeline;
        private final List<Storage> storages = new ArrayList<>();
        private final List<Uniform> uniforms = new ArrayList<>(2);
        private final List<Sampled> textures = new ArrayList<>(0);
        private final List<Image> images = new ArrayList<>(0);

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
            textures.add(new Sampled(slot, texture, null));
            return this;
        }

        /** A volume that kernels write to, to look up here. Outside of it is what is at its edge. */
        public DispatchBuilder volume(int slot, GpuVolume volume, boolean linear) {
            textures.add(new Sampled(slot, volume.sampled(linear, false), volume));
            return this;
        }

        public DispatchBuilder image(int unit, GpuVolume volume, GpuAccess access) {
            images.add(new Image(unit, volume, access));
            return this;
        }

        public void dispatch(int x) {
            dispatch(x, 1, 1);
        }

        public void dispatch(int x, int y, int z) {
            if (x > 0 && y > 0 && z > 0) commands.add(new Dispatch(pipeline, storages, uniforms, textures, images, x, y, z, null));
        }

        public void dispatchIndirect(GpuSlice arguments) {
            commands.add(new Dispatch(pipeline, storages, uniforms, textures, images, 0, 0, 0, arguments));
        }
    }
}
