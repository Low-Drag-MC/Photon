package com.lowdragmc.photon.client.vfx.runtime;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.SamplerAddress;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.SamplerFilter;
import com.lowdragmc.kilagraph.rendertype.runtime.KGBuiltinUniforms;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.CommandList.UniformRange;
import com.lowdragmc.photon.client.gpu.ComputePipeline;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.gpu.GpuSort;
import com.lowdragmc.photon.client.gpu.GpuTexture;
import com.lowdragmc.photon.client.vfx.cache.CacheLibrary;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.data.VFXDataContext;
import com.lowdragmc.photon.client.vfx.data.VFXScene;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.render.LiquidPass;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import static com.lowdragmc.photon.client.vfx.compiler.KernelInterface.*;

/**
 * Runs what effects have queued. The same stage of all of them goes side by side, so a hundred effects wait for the
 * GPU as often as one does. Everything here is on the render thread.
 */
public final class VFXScheduler {
    /** In steps, between two looks at how many particles are left. */
    private static final int READBACK_INTERVAL = 4;

    /** Work for the frame that follows the steps: writing out what is drawn. */
    public interface FrameWork {
        VFXInstance instance();

        /** Whose costs these are. */
        @Nullable
        default VFXInstance.SystemState owner() {
            return null;
        }

        /** The first half, which may ask for a sort before {@link #record}: those of all effects run side by side. */
        @Nullable
        default GpuSort.Job order(CommandList commands, Recorder recorder) {
            return null;
        }

        void record(CommandList commands, Recorder recorder);

        /** What needs the results of {@link #record}. */
        default void finish(CommandList commands, Recorder recorder) {
        }

        /** Called instead of what is left of the above when something about the effect does not work. */
        default void failed() {
        }
    }

    private static final Set<VFXInstance> pending = new LinkedHashSet<>();
    private static final List<FrameWork> frameWork = new ArrayList<>();

    private static int frames;
    /** Whether systems that have nothing to do are left out; else only for tests, which compare. */
    public static boolean rests = true;

    private VFXScheduler() {
    }

    public static void frameBegins() {
        frames++;
        GpuDevice.frameBegins();
        CacheLibrary.INSTANCE.sweep();
        LiquidPass.sweep();
    }

    /** Frames since launch, to tell whether one passed that left something out. */
    public static int frames() {
        return frames;
    }

    static void enqueue(VFXInstance instance) {
        pending.add(instance);
    }

    static void forget(VFXInstance instance) {
        pending.remove(instance);
    }

    /** Adds work to the next {@link #flush}, after all steps. */
    public static void afterSteps(FrameWork work) {
        frameWork.add(work);
    }

    public static boolean isIdle() {
        return pending.isEmpty() && frameWork.isEmpty();
    }

    /** For while no frame is being drawn. */
    public static void flush() {
        flush(null, null);
    }

    /** For a frame drawn from {@code camera} with {@code scene} already in it. */
    public static void flush(@Nullable Camera camera, @Nullable VFXScene scene) {
        if (isIdle()) return;
        var device = GpuDevice.get();
        // first of all: who hears of something may end an effect or start one
        if (device != null) device.pollReadbacks();
        for (var instance : List.copyOf(pending)) {
            if (instance.playback() != null && !instance.closed) instance.playback().tell(instance);
        }
        var instances = pending.stream().filter(instance -> !instance.closed).toList();
        var work = List.copyOf(frameWork);
        pending.clear();
        frameWork.clear();
        if (device == null) return;
        try {
            var commands = new CommandList(device);
            var recorder = new Recorder(commands, camera, scene);
            recordSteps(device, commands, recorder, instances);
            var sorts = new LinkedHashMap<GpuSort.Job, FrameWork>();
            for (var each : work) {
                output(commands, each, () -> {
                    var sort = each.order(commands, recorder);
                    if (sort != null) sorts.put(sort, each);
                });
            }
            sort(device, commands, sorts);
            for (var each : work) output(commands, each, () -> each.record(commands, recorder));
            for (var each : work) {
                output(commands, each, () -> each.finish(commands, recorder));
                if (each.instance().isBroken()) each.failed();
            }
            device.submit(commands);
        } catch (RuntimeException e) {
            // it must not take the frame along
            Photon.LOGGER.error("Running GPU effects failed", e);
            work.forEach(FrameWork::failed);
            // what was to be cleared this time is not
            for (var instance : instances) if (instance.wasReset) instance.resetPending = true;
        }
    }

    /**
     * Does {@code work} for one effect. When that fails it stops the effect alone: the list goes to the GPU with
     * everything the others put in, and what it already has of this one does no harm.
     */
    private static void guarded(VFXInstance instance, Runnable work) {
        if (instance.closed || instance.isBroken()) return;
        try {
            work.run();
        } catch (RuntimeException e) {
            instance.fail(e);
        }
    }

    private static void output(CommandList commands, FrameWork work, Runnable part) {
        guarded(work.instance(), () -> {
            var system = work.owner();
            if (system == null || system.meter() == null) part.run();
            else system.meter().outputs(commands, part, 1);
        });
    }

    /** All at once, side by side: who wants to know what that costs is told its share of it. */
    private static void sort(GpuDevice device, CommandList commands, Map<GpuSort.Job, FrameWork> sorts) {
        var sorter = sorts.isEmpty() ? null : GpuSort.get(device);
        if (sorter == null) return;
        Runnable sorting = () -> sorter.record(commands, List.copyOf(sorts.keySet()));
        double all = sorts.keySet().stream().mapToDouble(GpuSort.Job::size).sum();
        for (var each : sorts.entrySet()) {
            var system = each.getValue().owner();
            if (system == null || system.meter() == null) continue;
            var inner = sorting;
            sorting = () -> system.meter().outputs(commands, inner, each.getKey().size() / all);
        }
        sorting.run();
    }

    private static void steps(CommandList commands, VFXInstance.SystemState system, Runnable part) {
        if (system.meter() == null) part.run();
        else system.meter().steps(commands, part);
    }

    private record Turn(VFXInstance instance, VFXInstance.SystemState system, UniformRange uniforms, Map<String, Object> values) {
        CompiledVFX.ParticleSystem compiled() {
            return system.program().system();
        }
    }

    private static void recordSteps(GpuDevice device, CommandList commands, Recorder recorder, List<VFXInstance> instances) {
        for (var instance : instances) {
            guarded(instance, () -> {
                instance.allocate(device);
                instance.wasReset = instance.resetPending;
                if (instance.resetPending) reset(commands, instance);
            });
        }
        VFXBudget.share(commands);
        SmokeBudget.judge(device, VFXBudget.all());
        for (var instance : instances) {
            var next = instance.steps.peek();
            if (next == null) continue;
            if (instance.events().hasMail()) instance.touch();
            guarded(instance, () -> instance.events().deliver(device, commands, instance.program(), next.pose()));
        }

        while (true) {
            var shown = instances.stream().filter(instance -> instance.playback() != null && instance.playback().next(instance)).toList();
            if (shown.isEmpty()) break;
            for (var instance : shown) guarded(instance, () -> instance.playback().record(device, commands, recorder, instance));
            recordSmoke(device, commands, recorder, shown);
        }

        while (true) {
            var turns = new ArrayList<Turn>();
            var stepping = new ArrayList<VFXInstance>();
            for (var instance : instances) {
                var step = instance.steps.poll();
                if (step == null) continue;
                stepping.add(instance);
                // what was reported so far counts from the origin before
                if (instance.latest != null && (step.shift().lengthSquared() > 0 || step.silent() != instance.latest.silent())) {
                    instance.events().collect(commands, instance);
                }
                instance.latest = step;
                instance.events().stepped();
                instance.settle(step);
                var uniforms = recorder.step(instance, step);
                for (var system : instance.systems()) {
                    if (system.isResting()) continue;
                    system.wake(commands);
                    turns.add(new Turn(instance, system, uniforms, step.values()));
                }
            }
            if (stepping.isEmpty()) break;
            int levels = turns.stream().mapToInt(turn -> turn.compiled().level()).max().orElse(0);
            for (int level = 0; level <= levels; level++) {
                int at = level;
                recordStep(recorder, turns.stream().filter(turn -> turn.compiled().level() == at).toList());
            }
            recordSmoke(device, commands, recorder, stepping);
        }

        for (var instance : instances) {
            if (instance.latest == null || instance.isBroken()) continue;
            instance.events().collect(commands, instance);
            if (!instance.looksNow(READBACK_INTERVAL)) continue;
            int generation = instance.generation();
            for (var system : instance.systems()) {
                if (!system.isResting()) {
                    commands.readback(system.state.slice(0, STATE_HEADER), header -> {
                        if (!instance.closed && generation == instance.generation()) system.receive(header);
                    });
                }
                for (var smoke : system.smokes()) smoke.shown().look(commands, () -> !instance.closed && generation == instance.generation());
            }
        }
    }

    /** The latest step of what the particles of those effects feed. */
    private static void recordSmoke(GpuDevice device, CommandList commands, Recorder recorder, List<VFXInstance> instances) {
        record Rest(VFXInstance instance, VFXInstance.SystemState system, Iterator<Runnable> parts) {
        }
        var rests = new ArrayList<Rest>();
        for (var instance : instances) {
            var step = instance.latest;
            if (step == null) continue;
            guarded(instance, () -> instance.systems().forEach(system -> system.fitSmoke(device)));
            for (var system : instance.systems()) for (var smoke : system.smokes()) {
                guarded(instance, () -> rests.add(new Rest(instance, system, smoke.advance(commands, recorder, instance, system, step.duration(),
                        step.time(), step.pose()).iterator())));
            }
        }
        while (!rests.isEmpty()) {
            for (var rest : rests) {
                if (rest.parts.hasNext()) guarded(rest.instance, () -> steps(commands, rest.system, rest.parts.next()));
            }
            rests.removeIf(rest -> rest.instance.closed || rest.instance.isBroken() || !rest.parts.hasNext());
        }
    }

    private static void reset(CommandList commands, VFXInstance instance) {
        instance.resetPending = false;
        instance.events().reset(commands);
        for (var system : instance.systems()) {
            int capacity = system.program().system().capacity();
            int words = STATE_HEADER / 4 + system.program().system().slots();
            commands.kernel(system.program().reset).storage(LISTS, system.lists.all(), GpuAccess.WRITE)
                    .storage(STATE, system.state.all(), GpuAccess.WRITE)
                    .dispatch((Math.max(capacity, words) + GROUP_SIZE - 1) / GROUP_SIZE);
            system.wasReset();
        }
    }

    /** One step of systems that do not wait for each other. */
    private static void recordStep(Recorder recorder, List<Turn> turns) {
        recorder.prepare(turns, true, turn -> turn.compiled().spawn());
        forEach(recorder, turns, turn -> {
            var dispatch = recorder.bind(turn.instance, turn.system, turn.system.program().spawn, turn.compiled().spawn(), turn.uniforms, turn.values)
                    .storage(STATE, turn.system.state.all(), GpuAccess.READ_WRITE);
            if (turn.compiled().queue() >= 0) {
                dispatch.storage(QUEUE, turn.instance.events().queue(turn.compiled().queue()), GpuAccess.READ_WRITE);
            }
            dispatch.dispatch(1);
        });
        recorder.prepare(turns, true, turn -> turn.compiled().initialize());
        forEach(recorder, turns, turn -> {
            var dispatch = recorder.bind(turn.instance, turn.system, turn.system.program().initialize, turn.compiled().initialize(), turn.uniforms, turn.values)
                    .storage(ATTRIBUTES, turn.system.attributes.all(), GpuAccess.WRITE)
                    .storage(LISTS, turn.system.lists.all(), GpuAccess.READ_WRITE)
                    .storage(STATE, turn.system.state.all(), GpuAccess.READ);
            if (turn.compiled().queue() >= 0) {
                dispatch.storage(QUEUE, turn.instance.events().queue(turn.compiled().queue()), GpuAccess.READ);
            }
            dispatch.dispatchIndirect(turn.system.state.slice(INIT_GROUPS, 12));
        });

        record Go(Turn turn, int pass, int iteration) {
        }
        for (int round = 0; ; round++) {
            var goes = new ArrayList<Go>();
            for (var turn : turns) {
                int before = 0;
                var passes = turn.compiled().passes();
                for (int i = 0; i < passes.size(); i++) {
                    if (round >= before && round < before + passes.get(i).times()) goes.add(new Go(turn, i, passes.get(i).first() < 0 ? -1 : passes.get(i).first() + round - before));
                    before += passes.get(i).times();
                }
            }
            if (goes.isEmpty()) break;
            recorder.prepare(goes.stream().map(Go::turn).toList(), round == 0, turn -> goes.stream().filter(go -> go.turn == turn)
                    .map(go -> turn.compiled().passes().get(go.pass).kernel()).findFirst().orElseThrow());
            for (var go : goes) forEach(recorder, List.of(go.turn), turn -> {
                var pass = turn.compiled().passes().get(go.pass);
                var kernel = pass.kernel();
                var uniforms = go.iteration < 0 ? turn.uniforms : recorder.iteration(turn.instance, go.iteration, pass.all());
                var dispatch = recorder.bind(turn.instance, turn.system, turn.system.program().passes.get(go.pass), kernel, uniforms, turn.values)
                        .storage(ATTRIBUTES, turn.system.attributes.all(), GpuAccess.READ_WRITE)
                        .storage(LISTS, turn.system.lists.all(), GpuAccess.READ_WRITE)
                        .storage(STATE, turn.system.state.all(), GpuAccess.READ_WRITE);
                for (var queue : kernel.queues()) {
                    dispatch.storage(queue.storage(), turn.instance.events().queue(queue.queue()), GpuAccess.READ_WRITE);
                }
                dispatch.dispatchIndirect(turn.system.groups());
            });
        }
    }

    private static void forEach(Recorder recorder, List<Turn> turns, Consumer<Turn> work) {
        for (var turn : turns) {
            guarded(turn.instance, () -> steps(recorder.commands, turn.system, () -> work.accept(turn)));
        }
    }

    public static final class Recorder {
        /** @param variables by what they are set to: steps made up for at once may each have had other values */
        private record Shared(Map<Map<String, Object>, UniformRange> variables, UniformRange environment, List<GpuTexture> textures) {
        }

        private final CommandList commands;
        @Nullable
        private final Camera camera;
        private final VFXView view;
        @Nullable
        private final VFXScene scene;
        private final Map<VFXInstance, Shared> shared = new HashMap<>();
        // two effects can take equal steps with different seeds
        private final Map<VFXInstance.Step, UniformRange> steps = new IdentityHashMap<>();

        private Recorder(CommandList commands, @Nullable Camera camera, @Nullable VFXScene scene) {
            this.scene = scene;
            this.commands = commands;
            this.camera = camera;
            this.view = VFXView.of(camera);
        }

        @Nullable
        public Camera camera() {
            return camera;
        }

        public VFXView view() {
            return view;
        }

        /** A dispatch of {@code kernel} with everything bound but the storage its kind of kernel works on. */
        CommandList.DispatchBuilder bind(VFXInstance instance, VFXInstance.SystemState system, ComputePipeline pipeline,
                                         CompiledVFX.Kernel kernel, UniformRange step, Map<String, Object> values) {
            var dispatch = commands.kernel(pipeline);
            var inputs = shared.computeIfAbsent(instance, this::share);
            var variables = inputs.variables.computeIfAbsent(values, set -> {
                var block = instance.program().compiled().inputs().variables();
                return commands.uniforms(block.size(), (buffer, base) -> instance.writeVariables(block, buffer, base, set));
            });
            dispatch.uniform(VARIABLES_BINDING, variables).uniform(ENVIRONMENT_BINDING, inputs.environment)
                    .uniform(STEP_BINDING, step);
            for (int i = 0; i < inputs.textures.size(); i++) {
                dispatch.texture(GpuDevice.FIRST_TEXTURE_SLOT + i, inputs.textures.get(i));
            }
            bindData(instance, system, dispatch, kernel.data());
            return dispatch;
        }

        /** Has {@code data} ready for {@link #bindData}. */
        public void prepareData(VFXInstance instance, VFXInstance.SystemState system, List<CompiledVFX.Binding> data) {
            for (var each : data) {
                for (int round = 0; round < each.data().preparations(); round++) {
                    each.data().prepare(round, context(instance, system, false, false), commands);
                }
            }
        }

        public void bindData(VFXInstance instance, VFXInstance.SystemState system, CommandList.DispatchBuilder dispatch, List<CompiledVFX.Binding> data) {
            if (data.isEmpty()) return;
            var context = context(instance, system, false, false);
            for (var each : data) each.data().bind(context, commands, dispatch, each.slots());
        }

        /** @param unshifted whether the step has yet to move what is there along with the origin */
        private VFXDataContext context(VFXInstance instance, VFXInstance.SystemState system, boolean unshifted, boolean within) {
            var pose = Objects.requireNonNull(instance.latest).pose();
            return new VFXDataContext(instance, system, pose.origin(), pose.localToWorld(), view, scene, instance.latest.duration(),
                    unshifted ? instance.latest.shift() : new Vector3f(), within, instance.latest.index(), instance.generation());
        }

        private void prepare(List<Turn> turns, boolean unshifted, Function<Turn, CompiledVFX.Kernel> kernels) {
            int rounds = turns.stream().flatMap(turn -> kernels.apply(turn).data().stream())
                    .mapToInt(data -> data.data().preparations()).max().orElse(0);
            for (int i = 0; i < rounds; i++) {
                int round = i;
                forEach(this, turns, turn -> {
                    for (var data : kernels.apply(turn).data()) {
                        if (round >= data.data().preparations()) continue;
                        data.data().prepare(round, context(turn.instance, turn.system, unshifted, true), commands);
                    }
                });
            }
        }

        public boolean hasParticles(VFXInstance instance) {
            return !instance.closed && !instance.isBroken() && instance.latest != null && !instance.systems().isEmpty();
        }

        /** {@link #bind} for a kernel that only looks at the particles as the latest step left them. */
        @Nullable
        public CommandList.DispatchBuilder bindOutput(VFXInstance instance, VFXInstance.SystemState system, ComputePipeline pipeline,
                                                      CompiledVFX.Kernel kernel) {
            if (instance.latest == null) return null;
            prepareData(instance, system, kernel.data());
            return bind(instance, system, pipeline, kernel, step(instance, instance.latest), instance.values());
        }

        /** Null before its first. */
        @Nullable
        public UniformRange latestStep(VFXInstance instance) {
            return instance.latest == null ? null : step(instance, instance.latest);
        }

        private Shared share(VFXInstance instance) {
            var inputs = instance.program().compiled().inputs();
            var environment = commands.uniforms(inputs.environment().size(), (buffer, base) -> {
                KGBuiltinUniforms.fill(inputs.environment(), buffer, base);
                if (camera != null) KGBuiltinUniforms.fillCamera(inputs.environment(), buffer, base, camera.getPosition());
            });
            var textures = new ArrayList<GpuTexture>();
            for (var sampler : inputs.samplers()) {
                var texture = instance.texture(sampler);
                textures.add(new GpuTexture(Minecraft.getInstance().getTextureManager().getTexture(texture.texture()).getId(),
                        texture.filter() == SamplerFilter.LINEAR, texture.address() == SamplerAddress.REPEAT));
            }
            return new Shared(new IdentityHashMap<>(), environment, textures);
        }

        UniformRange step(VFXInstance instance, VFXInstance.Step step) {
            return steps.computeIfAbsent(step, key -> commands.uniforms(STEP.size(),
                    (buffer, base) -> write(buffer, base, instance, step)));
        }

        /** The latest step once more, for one of the iterations of a stage. */
        private UniformRange iteration(VFXInstance instance, int iteration, int all) {
            return commands.uniforms(STEP.size(), (buffer, base) -> {
                write(buffer, base, instance, Objects.requireNonNull(instance.latest));
                STEP.putInts(buffer, base, "pv_iteration", iteration);
                STEP.putInts(buffer, base, "pv_iterations", all);
            });
        }

        private static void write(ByteBuffer buffer, int base, VFXInstance instance, VFXInstance.Step step) {
            var localToWorld = step.pose().localToWorld();
            var origin = step.pose().origin();
            put(buffer, base, "pv_localToWorld", localToWorld);
            put(buffer, base, "pv_previousLocalToWorld", step.previous().localToWorld());
            put(buffer, base, "pv_worldToLocal", step.pose().worldToLocal());
            STEP.put(buffer, base, "pv_worldOrigin", (float) origin.x, (float) origin.y, (float) origin.z);
            STEP.put(buffer, base, "pv_stepTime", step.duration());
            STEP.put(buffer, base, "pv_shift", step.shift().x, step.shift().y, step.shift().z);
            STEP.put(buffer, base, "pv_time", step.time());
            STEP.put(buffer, base, "pv_objectVelocity", step.velocity().x, step.velocity().y, step.velocity().z);
            STEP.putInts(buffer, base, "pv_systemSeed", instance.seed());
            STEP.putInts(buffer, base, "pv_stepIndex", step.index());
            STEP.putInts(buffer, base, "pv_spawning", step.spawning() ? 1 : 0);
            STEP.put(buffer, base, "pv_detail", step.detail());
            STEP.put(buffer, base, "pv_stopped", step.stopped());
        }

        private static void put(ByteBuffer buffer, int base, String name, Matrix4f matrix) {
            STEP.put(buffer, base, name, matrix.get(new float[16]));
        }
    }

    /** From the space a system simulates in to coordinates counted from the camera. */
    public static Matrix4f toCamera(VFXSpace space, VFXPose pose, Vec3 eye) {
        var origin = pose.origin();
        var offset = new Matrix4f().translation((float) (origin.x - eye.x), (float) (origin.y - eye.y), (float) (origin.z - eye.z));
        return space == VFXSpace.LOCAL ? offset.mul(pose.localToWorld()) : offset;
    }
}
