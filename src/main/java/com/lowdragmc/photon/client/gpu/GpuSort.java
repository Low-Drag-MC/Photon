package com.lowdragmc.photon.client.gpu;

import com.lowdragmc.photon.Photon;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.jetbrains.annotations.Nullable;

/**
 * Sorts items of a few uints on the GPU, by the first, then the second and so on, smallest first. How many there are
 * only has to be known there: a buffer is a count, three unused uints and then the items. See {@code vfx_sort.glsl}.
 */
public final class GpuSort implements AutoCloseable {
    private static final int BLOCK = 512;
    private static final int GROUPS = 12;

    /** What is sorted: the uints of an item. */
    public enum Items {
        PAIRS(2), QUADS(4);

        private final int words;

        Items(int words) {
            this.words = words;
        }

        public int bytes() {
            return words * 4;
        }
    }

    private static final class Kernels implements AutoCloseable {
        private final ComputePipeline local, flip, disperse, localDisperse, prepare;

        private Kernels(GpuDevice device, Items items) throws ComputeCompileException {
            local = kernel(device, "SORT_LOCAL", items);
            flip = kernel(device, "SORT_FLIP", items);
            disperse = kernel(device, "SORT_DISPERSE", items);
            localDisperse = kernel(device, "SORT_LOCAL_DISPERSE", items);
            prepare = kernel(device, "SORT_PREPARE", items);
        }

        private static ComputePipeline kernel(GpuDevice device, String part, Items items) throws ComputeCompileException {
            return device.createPipeline(part, ShaderSource.kernel(Photon.id("vfx_sort"), part, "SORT_WORDS " + items.words));
        }

        @Override
        public void close() {
            local.close();
            flip.close();
            disperse.close();
            localDisperse.close();
            prepare.close();
        }
    }

    /** One buffer to sort. Holds the scratch it needs, so keep it with the buffer. */
    public static final class Job implements AutoCloseable {
        private final GpuSlice items;
        private final int levels;
        private final Items kind;
        private final GpuBuffer groups;

        private Job(GpuDevice device, GpuSlice items, int levels, Items kind) {
            this.items = items;
            this.levels = levels;
            this.kind = kind;
            this.groups = device.createBuffer("sort groups", (long) GROUPS * (1 + 2L * levels));
        }

        private GpuSlice group(int index) {
            return groups.slice((long) index * GROUPS, GROUPS);
        }

        @Override
        public void close() {
            groups.close();
        }
    }

    @Nullable
    private static GpuSort instance;
    /** Why there is none: asked every frame, so tried and said only once. */
    @Nullable
    private static ComputeCompileException failure;

    private final GpuDevice device;
    private final Map<Items, Kernels> kernels = new EnumMap<>(Items.class);

    private GpuSort(GpuDevice device) throws ComputeCompileException {
        this.device = device;
        for (var items : Items.values()) {
            kernels.put(items, new Kernels(device, items));
        }
    }

    /** The sort, or null where the driver refuses it. */
    @Nullable
    public static GpuSort get(GpuDevice device) {
        if (instance == null && failure == null) {
            try {
                instance = new GpuSort(device);
            } catch (ComputeCompileException e) {
                Photon.LOGGER.error("The GPU sort does not build, transparent particles stay unsorted", e);
                failure = e;
            }
        }
        return instance;
    }

    /** @param capacity the most items there can be in {@code buffer} */
    public Job job(GpuSlice buffer, int capacity, Items items) {
        int levels = 0;
        while ((long) BLOCK << levels < capacity) levels++;
        return new Job(device, buffer, levels, items);
    }

    /** Records the sorting of all of {@code jobs}, side by side: they share their barriers. */
    public void record(CommandList commands, List<Job> jobs) {
        int levels = 0;
        for (var job : jobs) {
            levels = Math.max(levels, job.levels);
            commands.kernel(kernels.get(job.kind).prepare).storage(0, job.items, GpuAccess.READ).storage(1, job.groups.all(), GpuAccess.WRITE)
                    .dispatch(1 + job.levels);
        }
        for (var job : jobs) {
            commands.kernel(kernels.get(job.kind).local).storage(0, job.items, GpuAccess.READ_WRITE).dispatchIndirect(job.group(0));
        }
        for (int level = 0; level < levels; level++) {
            int at = level;
            var deep = jobs.stream().filter(job -> at < job.levels).toList();
            int run = BLOCK << (level + 1);
            pass(commands, deep, level, kernels -> kernels.flip, run);
            for (int half = run >> 1; half > BLOCK; half >>= 1) {
                pass(commands, deep, level, kernels -> kernels.disperse, half);
            }
            for (var job : deep) {
                commands.kernel(kernels.get(job.kind).localDisperse).storage(0, job.items, GpuAccess.READ_WRITE)
                        .dispatchIndirect(job.group(2 + 2 * level));
            }
        }
    }

    private void pass(CommandList commands, List<Job> jobs, int level, Function<Kernels, ComputePipeline> kernel, int run) {
        var uniform = commands.uniforms(16, (buffer, base) -> buffer.putInt(base, run));
        for (var job : jobs) {
            commands.kernel(kernel.apply(kernels.get(job.kind))).storage(0, job.items, GpuAccess.READ_WRITE).uniform(0, uniform)
                    .dispatchIndirect(job.group(1 + 2 * level));
        }
    }

    /** Drops the kernels, for a resource reload. */
    public static void reload() {
        if (instance != null) instance.close();
        instance = null;
        failure = null;
    }

    @Override
    public void close() {
        kernels.values().forEach(Kernels::close);
    }
}
