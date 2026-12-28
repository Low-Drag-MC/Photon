package com.lowdragmc.photon.client.vfx.runtime;

import com.lowdragmc.kilagraph.rendertype.compiler.ComputeGraphCompiler;
import com.lowdragmc.kilagraph.rendertype.compiler.StageError;
import com.lowdragmc.kilagraph.rendertype.compiler.Std140Layout;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.AutoCloseCleaner;
import com.lowdragmc.photon.client.gpu.ComputeCompileException;
import com.lowdragmc.photon.client.gpu.ComputePipeline;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.gpu.ShaderSource;
import com.lowdragmc.photon.client.vfx.cache.RowLayout;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.compiler.KernelInterface;
import com.lowdragmc.photon.client.vfx.compiler.OutputGlsl;
import com.lowdragmc.photon.client.vfx.compiler.PlaybackGlsl;
import com.lowdragmc.photon.client.vfx.compiler.Problem;
import com.lowdragmc.photon.client.vfx.compiler.RibbonGlsl;
import com.lowdragmc.photon.client.vfx.compiler.VFXCompiler;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * A graph built for the GPU, shared by everything that plays it. The kernels of a step are built at once, those of an
 * output when a set of materials first needs them. They go when the last user forgets the program.
 */
public final class VFXProgram {

    private static final class Shared {
        final ComputePipeline pipeline;
        int users;

        private Shared(ComputePipeline pipeline) {
            this.pipeline = pipeline;
        }
    }

    /** By source: a graph being edited leaves most of its kernels as they were. */
    private static final Map<String, Shared> SHARED = new HashMap<>();

    /** The kernels, apart from the program so that they can outlive its last reference by one cleaning. */
    private static final class Kernels implements AutoCloseable {
        private final Set<String> sources = new LinkedHashSet<>();

        ComputePipeline start(GpuDevice device, String name, String glsl) {
            var kernel = SHARED.computeIfAbsent(glsl, source -> new Shared(device.startPipeline(name, source)));
            if (sources.add(glsl)) kernel.users++;
            return kernel.pipeline;
        }

        void require() throws ComputeCompileException {
            for (var source : sources) SHARED.get(source).pipeline.require();
        }

        /** So that a kernel that did not build is tried again when someone asks for the same. */
        void drop(ComputePipeline pipeline) {
            sources.removeIf(source -> {
                if (SHARED.get(source).pipeline != pipeline) return false;
                release(source);
                return true;
            });
        }

        private static void release(String source) {
            var kernel = SHARED.get(source);
            if (--kernel.users > 0) return;
            SHARED.remove(source);
            kernel.pipeline.close();
        }

        @Override
        public void close() {
            sources.forEach(Kernels::release);
            sources.clear();
        }
    }

    /** Asked for every frame, for which hashing all that an output is made of takes too long. */
    private record Part(Object of, @Nullable OutputGlsl.Variant variant) {
        @Override
        public boolean equals(Object o) {
            return o instanceof Part other && of == other.of && Objects.equals(variant, other.variant);
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(of) * 31 + Objects.hashCode(variant);
        }
    }

    public final class SystemProgram {
        private final CompiledVFX.ParticleSystem system;
        final ComputePipeline reset;
        final ComputePipeline spawn;
        final ComputePipeline initialize;
        final List<ComputePipeline> passes = new ArrayList<>();
        private final Map<Object, Later> drawing = new HashMap<>();

        private SystemProgram(CompiledVFX.ParticleSystem system) throws ComputeCompileException {
            this.system = system;
            int words = KernelInterface.STATE_HEADER / 4 + system.slots();
            reset = start("reset", ShaderSource.kernel(Photon.id("vfx_reset"), "PV_CAPACITY " + system.capacity() + "u",
                    "PV_WORDS " + words + "u"));
            spawn = start(system.spawn());
            initialize = start(system.initialize());
            for (var pass : system.passes()) {
                passes.add(start(pass.kernel()));
            }
        }

        public CompiledVFX.ParticleSystem system() {
            return system;
        }

        /** Null when it does not build. */
        @Nullable
        public ComputePipeline output(CompiledVFX.Output output, OutputGlsl.Variant variant) {
            return drawing.computeIfAbsent(new Part(output, variant), key -> new Later(output.kernel().name(),
                    OutputGlsl.program(output, variant))).get();
        }

        @Nullable
        public ComputePipeline bounds(CompiledVFX.Output output) {
            return drawing.computeIfAbsent(new Part(output, null), key -> new Later("bounds", OutputGlsl.boundsProgram(output))).get();
        }

        /**
         * One of someone else's, built when first asked for.
         *
         * @param key what it is known by next time
         */
        @Nullable
        public ComputePipeline kernel(String key, String name, Source source) {
            return drawing.computeIfAbsent(key, any -> new Later(name, source)).get();
        }

        /** Has {@link #kernel} built by the time it is asked for, or at least begun with. */
        public void prepare(String key, String name, Source source) {
            drawing.computeIfAbsent(key, any -> new Later(name, source));
        }

        /** For {@link VFXProbe}. */
        @Nullable
        ComputePipeline gather(int rows) {
            return drawing.computeIfAbsent("gather " + rows, key -> new Later("gather", () -> ShaderSource.kernel(Photon.id("vfx_gather"),
                    "PV_CAPACITY " + system.capacity() + "u", "PV_STRIDE " + system.layout().stride() + "u", "PV_ROWS " + rows + "u"))).get();
        }

        @Nullable
        ComputePipeline playback(RowLayout rows) {
            return drawing.computeIfAbsent(new Part(rows, null), key -> new Later("playback", PlaybackGlsl.program(system, rows))).get();
        }

        @Nullable
        public ComputePipeline order(String sort, boolean culls, OutputGlsl.Pick pick) {
            record Key(String sort, boolean culls, OutputGlsl.Pick pick) {
            }
            return drawing.computeIfAbsent(new Key(sort, culls, pick), key -> new Later("order " + sort,
                    OutputGlsl.orderProgram(system, sort, culls, pick))).get();
        }

        @Nullable
        public ComputePipeline ribbonOrder(CompiledVFX.Ribbon ribbon) {
            return drawing.computeIfAbsent(new Part(ribbon, null), key -> new Later("ribbon order", RibbonGlsl.orderProgram(system, ribbon))).get();
        }

        @Nullable
        public ComputePipeline segments(CompiledVFX.Output output, OutputGlsl.Variant variant) {
            return drawing.computeIfAbsent(new Part(Objects.requireNonNull(output.ribbon()), variant), key -> new Later("ribbon segments",
                    RibbonGlsl.segmentProgram(compiled.systems().indexOf(system), output, variant))).get();
        }
    }

    private final CompiledVFX compiled;
    private final List<SystemProgram> systems = new ArrayList<>();
    /** By queue. */
    private final Map<Integer, ComputePipeline> senders = new HashMap<>();
    private final Kernels kernels = new Kernels();
    private final List<Problem> problems = new ArrayList<>();

    private VFXProgram(CompiledVFX compiled) {
        this.compiled = compiled;
        AutoCloseCleaner.registerRenderThread(this, kernels);
    }

    /** Never throws: a program that did not build has {@link #problems} and no systems. */
    public static VFXProgram build(VFXGraph graph) {
        return build(VFXCompiler.compile(graph));
    }

    public static VFXProgram build(CompiledVFX compiled) {
        var program = new VFXProgram(compiled);
        for (StageError error : program.compiled.errors()) {
            program.problems.add(Problem.of(error));
        }
        var unsupported = GpuDevice.unsupportedReason();
        if (unsupported != null) program.problems.add(new Problem(Component.literal(unsupported), null));
        if (program.problems.isEmpty()) program.buildSystems();
        return program;
    }

    static VFXProgram failed(String problem) {
        var program = new VFXProgram(new CompiledVFX(new ComputeGraphCompiler.Inputs(new Std140Layout(),
                new Std140Layout(), List.of(), Map.of(), Map.of(), Map.of(), Map.of()), Set.of(), List.of(), List.of(), List.of(), List.of(), List.of(), Map.of()));
        program.problems.add(new Problem(Component.literal(problem), null));
        return program;
    }

    private void buildSystems() {
        try {
            for (var system : compiled.systems()) {
                systems.add(new SystemProgram(system));
            }
            for (var event : compiled.inputEvents()) {
                if (senders.containsKey(event.queue())) continue;
                var queue = compiled.queues().get(event.queue());
                senders.put(event.queue(), start("event", ShaderSource.kernel(Photon.id("vfx_event"),
                        "PV_QUEUE_CAPACITY " + queue.capacity() + "u", "PV_RECORD " + queue.recordWords() + "u")));
            }
            kernels.require();
        } catch (ComputeCompileException e) {
            Photon.LOGGER.error("A VFX graph does not build", e);
            problems.add(compiled.problem(e));
            systems.clear();
            senders.clear();
            kernels.close();
        }
    }

    private ComputePipeline start(CompiledVFX.Kernel kernel) throws ComputeCompileException {
        return start(kernel.name(), ShaderSource.resolve(kernel.name(), kernel.glsl()));
    }

    private ComputePipeline start(String name, String glsl) {
        var device = GpuDevice.get();
        if (device == null) throw new IllegalStateException("No device to build " + name + " on");
        return kernels.start(device, name, glsl);
    }

    public interface Source {
        String glsl() throws ComputeCompileException;
    }

    /** A kernel under way. */
    private final class Later {
        /** Null when it does not build: said once, not again every frame. */
        @Nullable
        private ComputePipeline pipeline;
        private boolean built;

        Later(String name, String glsl) {
            this(name, () -> ShaderSource.resolve(name, glsl));
        }

        Later(String name, Source source) {
            try {
                pipeline = start(name, source.glsl());
            } catch (ComputeCompileException e) {
                refused(e);
            }
        }

        @Nullable
        ComputePipeline get() {
            if (built || pipeline == null) return pipeline;
            built = true;
            try {
                pipeline.require();
            } catch (ComputeCompileException e) {
                kernels.drop(pipeline);
                pipeline = null;
                refused(e);
            }
            return pipeline;
        }

        private void refused(ComputeCompileException e) {
            Photon.LOGGER.error("A kernel of a VFX graph does not build", e);
            problems.add(compiled.problem(e));
        }
    }

    public CompiledVFX compiled() {
        return compiled;
    }

    public List<SystemProgram> systems() {
        return systems;
    }

    ComputePipeline sender(int queue) {
        return senders.get(queue);
    }

    /** For the user to read; empty when all is well. */
    public List<Problem> problems() {
        return problems;
    }
}
