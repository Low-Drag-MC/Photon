package com.lowdragmc.photon.client.vfx.runtime;

import com.lowdragmc.kilagraph.rendertype.compiler.ComputeGraphCompiler;
import com.lowdragmc.kilagraph.rendertype.compiler.StageError;
import com.lowdragmc.kilagraph.rendertype.compiler.Std140Layout;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.AutoCloseCleaner;
import com.lowdragmc.photon.client.PhotonParticleManager;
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
import com.lowdragmc.photon.client.vfx.liquid.LiquidData;
import com.lowdragmc.photon.client.vfx.liquid.LiquidGrid;
import com.lowdragmc.photon.client.vfx.liquid.LiquidLook;
import com.lowdragmc.photon.client.vfx.liquid.LiquidSettings;
import com.lowdragmc.photon.client.vfx.smoke.SmokeGrid;
import com.lowdragmc.photon.client.vfx.smoke.SmokeSettings;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * A graph built for the GPU, shared by everything that plays it. The kernels of a step are built at once, those of an
 * output when a set of materials first needs them. They go when the last user forgets the program.
 *
 * <p>Building goes on beside the game: {@link #isReady} says when it is done, and whoever asks for more than that
 * before waits for it.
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

        /** What {@code before} had for its outputs, begun with before anyone asks for it. */
        private void prepareLike(SystemProgram before) {
            var outputs = before.system.outputs();
            for (var key : before.drawing.keySet()) {
                if (key instanceof Order(var own, var sort, var culls, var pick)) {
                    int at = own == null ? 0 : outputs.indexOf(own);
                    if (at < system.outputs().size()) order(new Order(own == null ? null : system.outputs().get(at), sort, culls, pick));
                } else if (key instanceof Part(var of, var variant)) {
                    for (int i = 0; i < outputs.size() && i < system.outputs().size(); i++) {
                        var then = outputs.get(i);
                        var now = system.outputs().get(i);
                        if (then.shape() != now.shape()) continue;
                        if (then == of && variant == null) boundsOf(now);
                        else if (then == of) outputOf(now, variant);
                        else if (then.ribbon() == of && now.ribbon() != null && variant == null) ribbonOrderOf(now.ribbon());
                        else if (then.ribbon() == of && now.ribbon() != null) segmentsOf(now, variant);
                    }
                }
            }
        }

        private SystemProgram(CompiledVFX.ParticleSystem system) throws ComputeCompileException {
            this.system = system;
            int words = KernelInterface.STATE_HEADER / 4 + system.slots();
            reset = need("reset", ShaderSource.kernel(Photon.id("vfx_reset"), "PV_CAPACITY " + system.capacity() + "u",
                    "PV_WORDS " + words + "u"));
            spawn = need(system.spawn());
            initialize = need(system.initialize());
            for (var pass : system.passes()) {
                passes.add(need(pass.kernel()));
            }
        }

        public CompiledVFX.ParticleSystem system() {
            return system;
        }

        /** What the gas of one of its outputs is like by now, see {@link VFXProgram#tune}. */
        public SmokeSettings.Source smoke(CompiledVFX.Output output) {
            return smokes.getOrDefault(output.id(), Objects.requireNonNull(output.smoke()));
        }

        /** Whether particles fill the space around them with the gas of one of its outputs. */
        public boolean isFilled(CompiledVFX.Output smoke) {
            int index = compiled.systems().indexOf(system);
            return smoke.fills() || compiled.systems().stream().flatMap(other -> other.outputs().stream()).anyMatch(output -> output.fills() && output.feeds() == index);
        }

        /** The same for how a liquid is drawn. */
        public LiquidLook.Source liquid(CompiledVFX.Output output) {
            return liquids.getOrDefault(output.id(), Objects.requireNonNull(output.liquid()));
        }

        /** What kind of liquid its particles are. Null when they are none. */
        @Nullable
        public LiquidSettings liquid() {
            var tuned = flows.get(system.id());
            return tuned == null ? LiquidData.of(system) : tuned;
        }

        /** Whether nothing it was asked for is still being built. */
        public boolean isBuilt() {
            return waits() || drawing.values().stream().allMatch(Later::isReady);
        }

        /** Null when it does not build, or as long as it has not. */
        @Nullable
        public ComputePipeline output(CompiledVFX.Output output, OutputGlsl.Variant variant) {
            return outputOf(output, variant).getIfReady();
        }

        /** Waits for it. Null when it does not build. */
        @Nullable
        public ComputePipeline requireOutput(CompiledVFX.Output output, OutputGlsl.Variant variant) {
            return outputOf(output, variant).get();
        }

        /** Has it built beforehand. */
        public void prepareOutput(CompiledVFX.Output output, OutputGlsl.Variant variant) {
            outputOf(output, variant);
            if (output.ribbon() == null) return;
            ribbonOrderOf(output.ribbon());
            if (output.ribbon().carried()) carriedOf(output.ribbon(), variant.custom());
            segmentsOf(output, variant);
        }

        public void prepareOrder(CompiledVFX.Output output, String sort, boolean culls, OutputGlsl.Pick pick) {
            order(Order.of(output, sort, culls, pick));
        }

        private Later outputOf(CompiledVFX.Output output, OutputGlsl.Variant variant) {
            return drawing.computeIfAbsent(new Part(output, variant), key -> new Later(output.kernel().name(), OutputGlsl.program(output, variant)));
        }

        @Nullable
        public ComputePipeline bounds(CompiledVFX.Output output) {
            return boundsOf(output).getIfReady();
        }

        private Later boundsOf(CompiledVFX.Output output) {
            return drawing.computeIfAbsent(new Part(output, null), key -> new Later("bounds", OutputGlsl.boundsProgram(output)));
        }

        /**
         * One of someone else's, built when first asked for. Waits for it.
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
        public ComputePipeline order(CompiledVFX.Output output, String sort, boolean culls, OutputGlsl.Pick pick) {
            return order(Order.of(output, sort, culls, pick)).getIfReady();
        }

        private Later order(Order order) {
            return drawing.computeIfAbsent(order, key -> new Later("order " + order.sort, OutputGlsl.orderProgram(system, order.own, order.sort, order.culls, order.pick)));
        }

        @Nullable
        public ComputePipeline ribbonOrder(CompiledVFX.Ribbon ribbon) {
            return ribbonOrderOf(ribbon).getIfReady();
        }

        private Later ribbonOrderOf(CompiledVFX.Ribbon ribbon) {
            return drawing.computeIfAbsent(new Part(ribbon, null), key -> new Later("ribbon order", RibbonGlsl.orderProgram(system, ribbon)));
        }

        @Nullable
        public ComputePipeline carried(CompiledVFX.Ribbon ribbon, OutputGlsl.Variant variant) {
            return carriedOf(ribbon, variant.custom()).getIfReady();
        }

        private Later carriedOf(CompiledVFX.Ribbon ribbon, boolean custom) {
            return drawing.computeIfAbsent("carried " + ribbon + custom, key -> new Later("ribbon carried", RibbonGlsl.carryProgram(ribbon, custom)));
        }

        @Nullable
        public ComputePipeline segments(CompiledVFX.Output output, OutputGlsl.Variant variant) {
            return segmentsOf(output, variant).getIfReady();
        }

        private Later segmentsOf(CompiledVFX.Output output, OutputGlsl.Variant variant) {
            return drawing.computeIfAbsent(new Part(Objects.requireNonNull(output.ribbon()), variant), key -> new Later("ribbon segments",
                    RibbonGlsl.segmentProgram(compiled.systems().indexOf(system), output, variant)));
        }
    }

    /** @param own null for one that any output of the system can use */
    private record Order(@Nullable CompiledVFX.Output own, String sort, boolean culls, OutputGlsl.Pick pick) {
        static Order of(CompiledVFX.Output output, String sort, boolean culls, OutputGlsl.Pick pick) {
            return new Order(output.places() ? output : null, sort, culls, pick);
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Order other && own == other.own && sort.equals(other.sort) && culls == other.culls && pick == other.pick;
        }

        @Override
        public int hashCode() {
            return Objects.hash(System.identityHashCode(own), sort, culls, pick);
        }
    }

    private CompiledVFX compiled;
    private Map<String, String> sources = Map.of();
    private final Map<UUID, SmokeSettings.Source> smokes = new HashMap<>();
    private final Map<UUID, LiquidLook.Source> liquids = new HashMap<>();
    private final Map<UUID, LiquidSettings> flows = new HashMap<>();
    private final List<SystemProgram> systems = new ArrayList<>();
    @Nullable
    private List<List<Integer>> callers;
    /** By queue. */
    private final Map<Integer, ComputePipeline> senders = new HashMap<>();
    private final Kernels kernels = new Kernels();
    /** Those of a step, without which nothing can play. */
    private final List<ComputePipeline> needed = new ArrayList<>();
    private boolean built = true;
    private boolean underWay;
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
        return build(compiled, Map.of());
    }

    /** The kernels of a step with all they include, by what they were compiled to: on any thread, for {@link #build(CompiledVFX, Map)}. */
    static Map<String, String> sources(CompiledVFX compiled) {
        var sources = new HashMap<String, String>();
        for (var system : compiled.systems()) {
            var kernels = Stream.concat(Stream.of(system.spawn(), system.initialize()), system.passes().stream().map(CompiledVFX.Pass::kernel));
            for (var kernel : kernels.toList()) {
                try {
                    sources.put(kernel.glsl(), ShaderSource.resolve(kernel.name(), kernel.glsl()));
                } catch (ComputeCompileException e) {
                    // said when it is built
                }
            }
        }
        return sources;
    }

    static VFXProgram build(CompiledVFX compiled, Map<String, String> sources) {
        var program = new VFXProgram(compiled);
        program.sources = sources;
        for (StageError error : program.compiled.errors()) {
            program.problems.add(Problem.of(error));
        }
        var unsupported = GpuDevice.unsupportedReason();
        if (unsupported != null) program.problems.add(new Problem(Component.literal(unsupported), null));
        if (program.problems.isEmpty()) program.begin();
        program.sources = Map.of();
        return program;
    }

    // ---- waiting -----------------------------------------------------------------------------

    /** Tests want to see what they play from its first tick on. */
    private static int waiting = Boolean.getBoolean("photon.vfx.wait") ? 1 : 0;
    private static boolean held;

    /** Has everything built when it is asked for, for what must not miss anything. Render thread only. */
    public static void setWaiting(boolean on) {
        waiting += on ? 1 : -1;
    }

    public static boolean waits() {
        return waiting > 0 || PhotonParticleManager.isFastSimulation();
    }

    /** For tests: whether the driver takes for ever. */
    public static void hold(boolean on) {
        held = on;
    }

    private static boolean isDone(ComputePipeline pipeline) {
        return !held && pipeline.isReady();
    }

    /** Whether nothing it was asked for so far is still being built. */
    public boolean isReady() {
        return !underWay && (waits() || needed.stream().allMatch(VFXProgram::isDone) && systems.stream().allMatch(SystemProgram::isBuilt));
    }

    /** Waits for all it was asked for so far. */
    public void require() {
        for (var system : systems) system.drawing.values().forEach(Later::begin);
        for (var system : systems()) List.copyOf(system.drawing.values()).forEach(Later::get);
    }

    /** Begins with what {@code before} was drawn with, too: this one will most likely be drawn the same way. */
    public void prepareLike(VFXProgram before) {
        if (built) return;
        for (var system : systems) {
            for (var other : before.systems) if (other.system.id().equals(system.system.id())) system.prepareLike(other);
        }
    }

    private static VFXProgram empty() {
        return new VFXProgram(new CompiledVFX(new ComputeGraphCompiler.Inputs(new Std140Layout(),
                new Std140Layout(), List.of(), Map.of(), Map.of(), Map.of(), Map.of()), Set.of(), List.of(), List.of(), List.of(), List.of(), List.of(), Map.of(), null));
    }

    /** Never ready. */
    static VFXProgram underWay() {
        var program = empty();
        program.underWay = true;
        return program;
    }

    static VFXProgram failed(String problem) {
        var program = empty();
        program.problems.add(new Problem(Component.literal(problem), null));
        return program;
    }

    private void begin() {
        built = false;
        try {
            for (var system : compiled.systems()) {
                systems.add(new SystemProgram(system));
            }
            for (var event : compiled.inputEvents()) {
                if (senders.containsKey(event.queue())) continue;
                var queue = compiled.queues().get(event.queue());
                senders.put(event.queue(), need("event", ShaderSource.kernel(Photon.id("vfx_event"),
                        "PV_QUEUE_CAPACITY " + queue.capacity() + "u", "PV_RECORD " + queue.recordWords() + "u")));
            }
            for (var system : systems) {
                LiquidGrid.prepare(system);
                for (var output : system.system.outputs()) SmokeGrid.prepare(system, output);
            }
        } catch (ComputeCompileException e) {
            fail(e);
        }
    }

    private void finish() {
        if (built) return;
        built = true;
        needed.forEach(ComputePipeline::begin);
        try {
            for (var pipeline : needed) pipeline.require();
        } catch (ComputeCompileException e) {
            fail(e);
        }
        needed.clear();
    }

    private void fail(ComputeCompileException e) {
        Photon.LOGGER.error("A VFX graph does not build", e);
        problems.add(compiled.problem(e));
        built = true;
        systems.clear();
        senders.clear();
        needed.clear();
        kernels.close();
    }

    private ComputePipeline need(CompiledVFX.Kernel kernel) throws ComputeCompileException {
        var source = sources.get(kernel.glsl());
        return need(kernel.name(), source == null ? ShaderSource.resolve(kernel.name(), kernel.glsl()) : source);
    }

    private ComputePipeline need(String name, String glsl) {
        var pipeline = start(name, glsl);
        needed.add(pipeline);
        return pipeline;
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

        void begin() {
            if (!built && pipeline != null) pipeline.begin();
        }

        boolean isReady() {
            return built || pipeline == null || isDone(pipeline);
        }

        @Nullable
        ComputePipeline getIfReady() {
            return waits() || isReady() ? get() : null;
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

    /**
     * Goes on with the values of {@code other}, for all that plays it. False, with nothing done, when they are not all
     * that is different about it.
     */
    public boolean tune(CompiledVFX other) {
        if (!compiled.isLike(other)) return false;
        for (var system : other.systems()) {
            var flow = LiquidData.of(system);
            if (flow != null) flows.put(system.id(), flow);
            for (var output : system.outputs()) {
                if (output.smoke() != null) smokes.put(output.id(), output.smoke());
                if (output.liquid() != null) liquids.put(output.id(), output.liquid());
            }
        }
        compiled = compiled.with(other);
        return true;
    }

    public CompiledVFX compiled() {
        return compiled;
    }

    public List<SystemProgram> systems() {
        finish();
        return systems;
    }

    /** The systems, by index, whose particles can ask for births in that one. */
    List<Integer> callers(int system) {
        if (callers == null) callers = systems.stream().map(each -> callersOf(each.system.queue())).toList();
        return callers.get(system);
    }

    private List<Integer> callersOf(int queue) {
        if (queue < 0) return List.of();
        return IntStream.range(0, systems.size()).filter(i -> systems.get(i).system.passes().stream()
                .anyMatch(pass -> pass.kernel().queues().stream().anyMatch(binding -> binding.queue() == queue))).boxed().toList();
    }

    ComputePipeline sender(int queue) {
        return senders.get(queue);
    }

    /** For the user to read; empty when all is well, or as long as it is not known. */
    public List<Problem> problems() {
        if (isReady()) finish();
        return problems;
    }
}
