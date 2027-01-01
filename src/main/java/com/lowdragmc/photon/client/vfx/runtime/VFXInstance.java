package com.lowdragmc.photon.client.vfx.runtime;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslFormat;
import com.lowdragmc.kilagraph.rendertype.compiler.SamplerDefault;
import com.lowdragmc.kilagraph.rendertype.compiler.Std140Layout;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.AutoCloseCleaner;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.EntityModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.gpu.GpuSlice;
import com.lowdragmc.photon.client.vfx.cache.CacheLibrary;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.compiler.KernelInterface;
import com.lowdragmc.photon.client.vfx.liquid.LiquidData;
import com.lowdragmc.photon.client.vfx.smoke.SmokeGrid;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * One effect playing a {@link VFXProgram}: its particles, its clock and the values it gives the exposed variables.
 * Moving it on only queues steps; {@link VFXScheduler} runs those of every effect together.
 */
public final class VFXInstance implements AutoCloseable {
    /** A longer stretch of time is cut into steps of this many seconds: one game tick. */
    public static final double LONGEST_STEP = 0.05;
    /**
     * What an effect makes up at once. The rest is skipped after a pause of the game; for a prewarm, or wherever else it
     * is to begin, it follows with the next calls.
     */
    private static final int MOST_STEPS_AT_ONCE = 200;
    /** Seconds before its next birth that a system is back from its rest. */
    private static final float EARLY = 0.05f;

    public static final class SystemState implements AutoCloseable {
        private final VFXProgram.SystemProgram program;
        // what one of them fails to get the others give back
        GpuBuffer attributes;
        GpuBuffer lists;
        GpuBuffer state;
        // as of the last readback
        private int alive;
        private boolean finished;
        private int stepsSeen;
        private int born;
        private boolean bornSince;
        /** Whether nothing lived from one readback to the next, so that nothing can have asked for births either. */
        private boolean quiet;
        private float wake;
        private boolean resting;
        /** Seconds it was left out for. */
        private double rested;
        /** {@link KernelInterface#LIMIT} as it was last set. */
        private int limit;
        @Nullable
        private VFXMeter meter;
        /** For {@link SmokeBudget}, of an effect that nobody else measures. */
        @Nullable
        private VFXMeter smokeMeter;
        private final Map<Object, AutoCloseable> extras = new HashMap<>();
        private final List<SmokeGrid> smokes = new ArrayList<>(0);

        /** @param smokeDetail see {@link SmokeGrid#create} */
        private SystemState(GpuDevice device, VFXInstance instance, VFXProgram.SystemProgram program, float smokeDetail) {
            this.program = program;
            var system = program.system();
            long capacity = system.capacity();
            try {
                attributes = device.createBuffer("vfx attributes", capacity * Math.max(1, system.layout().stride()) * 4);
                lists = device.createBuffer("vfx lists", capacity * 3 * 4);
                state = device.createBuffer("vfx state", KernelInterface.STATE_HEADER + system.slots() * 4L);
                for (var output : system.outputs()) {
                    var smoke = output.smoke() == null ? null : SmokeGrid.create(device, instance, program, output, smokeDetail);
                    if (smoke == null) continue;
                    smokes.add(smoke);
                    smoke.feed(this, output);
                }
            } catch (RuntimeException e) {
                close();
                throw e;
            }
        }

        public VFXProgram.SystemProgram program() {
            return program;
        }

        public GpuBuffer attributes() {
            return attributes;
        }

        public GpuBuffer lists() {
            return lists;
        }

        public GpuBuffer state() {
            return state;
        }

        /** Null while nobody wants to know. */
        @Nullable
        public VFXMeter meter() {
            return meter == null && smokeMeter != null && SmokeBudget.isTimed() ? smokeMeter : meter;
        }

        /** What a frame of its smoke takes the graphics card, in milliseconds, with its particles. */
        double smokeMillis() {
            return smokeMeter == null || meter != null ? 0 : smokeMeter.recent();
        }

        /** Whether that changed anything. */
        boolean resizeSmoke(GpuDevice device, float detail) {
            for (int i = 0; i < smokes.size(); i++) {
                var other = smokes.get(i).resized(device, detail);
                if (other == smokes.set(i, other)) continue;
                return true;
            }
            return false;
        }

        void fitSmoke(GpuDevice device) {
            smokes.replaceAll(smoke -> smoke.fitted(device));
        }

        /** Those of its outputs that have one. */
        public List<SmokeGrid> smokes() {
            return smokes;
        }

        /** Null when it has none, or none that runs. */
        @Nullable
        public SmokeGrid smoke(CompiledVFX.Output output) {
            return smokes.stream().filter(smoke -> smoke.output() == output).findFirst().map(SmokeGrid::shown).orElse(null);
        }

        /** Group counts that cover every living particle, with at least one. */
        public GpuSlice groups() {
            return state.slice(KernelInterface.UPDATE_GROUPS, 12);
        }

        void receive(ByteBuffer header) {
            int steps = header.getInt(KernelInterface.STEPS);
            // what was asked for before it was left out of some
            if (steps < stepsSeen) return;
            stepsSeen = steps;
            int before = alive;
            alive = header.getInt(KernelInterface.ALIVE);
            finished = header.getInt(KernelInterface.FINISHED) != 0;
            wake = header.getFloat(KernelInterface.WAKE);
            int next = header.getInt(KernelInterface.NEXT_ID);
            bornSince = next != born;
            born = next;
            quiet = before == 0 && alive == 0 && !bornSince;
        }

        /**
         * Whether {@code step} makes no difference to it: it has no particles, and none of its triggers brings one. Those
         * that others bring are not considered.
         *
         * @param touched the last step with something new to go by
         */
        private boolean canRest(Step step, int touched) {
            return alive == 0 && stepsSeen > touched && (program.system().queue() < 0 || quiet) && program.system().grid() == null
                    && step.time + EARLY + 8 * Math.ulp(step.time) < wake;
        }

        private void rest(Step step) {
            stepsSeen = step.index + 1;
            rested += step.duration;
            if (meter != null) meter.rested();
        }

        /** Has it go on where it would be by now. */
        void wake(CommandList commands) {
            if (rested == 0) return;
            commands.fill(state.slice(KernelInterface.RESTED, 4), Float.floatToRawIntBits((float) rested));
            rested = 0;
        }

        /** Whether it was left out of the latest step, as it has no particles and gets none. There is nothing to draw then either. */
        public boolean isResting() {
            return resting;
        }

        private void forget() {
            alive = 0;
            finished = false;
            stepsSeen = 0;
            born = 0;
            bornSince = false;
            quiet = false;
            wake = 0;
            resting = false;
            rested = 0;
            smokes.forEach(SmokeGrid::reset);
        }

        private boolean isSmoking() {
            return smokes.stream().anyMatch(SmokeGrid::isVisible);
        }

        public int alive() {
            return alive;
        }

        void limit(CommandList commands, long most) {
            int wanted = most >= program.system().capacity() ? 0 : (int) most + 1;
            if (wanted == limit) return;
            limit = wanted;
            commands.fill(state.slice(KernelInterface.LIMIT, 4), wanted);
        }

        /** After a kernel cleared its state. */
        void wasReset() {
            limit = 0;
        }

        /** Something a data interface keeps for this system, made on first use and closed with it. */
        @SuppressWarnings("unchecked")
        public <T extends AutoCloseable> T extra(Object key, Supplier<T> create) {
            return (T) extras.computeIfAbsent(key, any -> create.get());
        }

        /** The same if there is one by now, for who reads what another keeps. */
        @Nullable
        @SuppressWarnings("unchecked")
        public <T extends AutoCloseable> T existing(Object key) {
            return (T) extras.get(key);
        }

        @Override
        public void close() {
            for (var buffer : new GpuBuffer[]{attributes, lists, state}) if (buffer != null) buffer.close();
            smokes.forEach(SmokeGrid::close);
            for (var extra : extras.values()) {
                try {
                    extra.close();
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }
        }
    }

    /**
     * @param index  counts from the last reset
     * @param values what the variables were set to for it
     * @param silent whether nobody is told what the particles report in it
     * @param detail the share of its births it gets
     * @param stopped seconds since the effect was told to stop
     */
    record Step(float duration, float time, VFXPose pose, VFXPose previous, Vector3f shift, Vector3f velocity,
                boolean spawning, int index, Map<String, Object> values, boolean silent, float detail, float stopped) {
    }

    private final VFXProgram program;
    @Nullable
    private final VFXPlayback playback;
    private final Map<String, Object> values = new HashMap<>();
    private Map<String, Object> taken = Map.of();
    private final Map<IModelSource, IModelSource> models = new HashMap<>(), stills = new HashMap<>();
    /** Those that may hide whom they show, as of the last step that looked at them. */
    private final List<EntityModelSource> hiding = new ArrayList<>(0);
    final ArrayDeque<Step> steps = new ArrayDeque<>();
    final Map<String, List<Consumer<VFXEvent>>> listeners = new HashMap<>();
    private final Systems systems;
    private VFXHost host = VFXHost.NOWHERE;
    private int seed;
    boolean resetPending = true;
    /** With the latest list of commands. */
    boolean wasReset;
    /** Seconds since the last reset that steps are queued for. */
    private double clock;
    /** How far it was told to go to begin with: up to there nothing is skipped. */
    private double beginning;
    private int stepCount;
    @Nullable
    private VFXPose pose;
    /** The step uniforms of the latest step, for outputs to read along. */
    @Nullable
    Step latest;
    /** Seconds every step takes, 0 to have them follow whoever asks for time to pass. */
    private double fixedStep;
    private boolean silent;
    private float detail = 1;
    private double distance;
    private int stoppedAfter = -1;
    /** When it was told to stop, by the {@link #clock}. */
    private double stoppedAt = Double.NaN;
    /** The step in which what code sent last is born. */
    private int busyUntil;
    /** The last step with other values, or another graph behind it, than the one before; or with mail. */
    private int touched;
    @Nullable
    private Step before;
    @Nullable
    private CompiledVFX compiledBefore;
    /** The number of the reset a readback has to belong to. */
    private int generation;
    /** The step from which on the GPU is asked again how many particles are left. */
    private int nextLook;
    private boolean broken;
    private boolean sparing = true;
    private boolean measured;
    boolean closed;

    /** The buffers, apart so that they can outlive a forgotten instance by one cleaning. */
    private static final class Systems implements AutoCloseable {
        private final List<SystemState> all = new ArrayList<>();
        private final EventBox events;

        private Systems(EventBox events) {
            this.events = events;
        }

        @Override
        public void close() {
            all.forEach(SystemState::close);
            all.clear();
            events.close();
        }
    }

    public VFXInstance(VFXProgram program) {
        this(program, null);
    }

    /** @param cache what it shows instead of running the simulation; nothing that is sent or set makes a difference then */
    public VFXInstance(VFXProgram program, @Nullable CacheLibrary.Loaded cache) {
        this.program = program;
        this.playback = cache == null ? null : new VFXPlayback(cache, program.compiled());
        this.systems = new Systems(new EventBox(program.compiled()));
        AutoCloseCleaner.registerRenderThread(this, systems);
    }

    public VFXProgram program() {
        return program;
    }

    @Nullable
    public CacheLibrary.Loaded cache() {
        return playback == null ? null : playback.loaded();
    }

    @Nullable
    VFXPlayback playback() {
        return playback;
    }

    /** Has it get all of its particles whatever the player allows for. */
    public void neverSpare() {
        sparing = false;
    }

    public void setHost(VFXHost host) {
        this.host = host;
    }

    public VFXHost host() {
        return host;
    }

    public int seed() {
        return seed;
    }

    /** The buffers, in the order of {@link VFXProgram#systems}; empty before anything ran. */
    public List<SystemState> systems() {
        return systems.all;
    }

    public void reset(int seed) {
        this.seed = seed;
        steps.clear();
        resetPending = true;
        clock = 0;
        stepCount = 0;
        pose = null;
        latest = null;
        stoppedAfter = -1;
        stoppedAt = Double.NaN;
        busyUntil = 0;
        touched = 0;
        before = null;
        nextLook = 0;
        broken = false;
        generation++;
        models.clear();
        stills.clear();
        hiding.clear();
        systems.events.clear();
        systems.all.forEach(SystemState::forget);
        if (playback != null) playback.reset();
    }

    /** Has the next step be one that every system has to see. */
    void touch() {
        var next = steps.peek();
        if (next != null) touched = next.index;
    }

    /**
     * Decides which systems {@code step} is for. The others neither have particles nor get any in it, from their own
     * triggers or from each other.
     */
    void settle(Step step) {
        if (before == null || before.values != step.values || before.spawning != step.spawning || compiledBefore != program.compiled()) {
            touched = step.index;
            hiding.clear();
        }
        before = step;
        compiledBefore = program.compiled();
        for (var system : systems.all) system.resting = VFXScheduler.rests && system.canRest(step, touched);
        for (boolean settled = false; !settled; ) {
            settled = true;
            for (int i = 0; i < systems.all.size(); i++) {
                var system = systems.all.get(i);
                if (!system.resting || program.callers(i).stream().allMatch(caller -> systems.all.get(caller).resting)) continue;
                system.resting = false;
                settled = false;
            }
        }
        for (var system : systems.all) if (system.resting) system.rest(step);
        // nobody asks for what those that rest look like, and some have to be told how time goes by
        if (systems.all.stream().noneMatch(SystemState::isResting)) return;
        var moment = moment(step.pose);
        models.values().forEach(model -> model.shown(moment));
        hiding.forEach(model -> model.hide(moment, this));
    }

    /** Has whom {@code model} hides stay hidden also while the particles that took their place rest. */
    public void hides(EntityModelSource model) {
        if (!hiding.contains(model)) hiding.add(model);
    }

    private IModelSource.Moment moment(VFXPose pose) {
        return new IModelSource.Moment(host.level(), host.owner(), pose.origin(), pose.localToWorld(), clock);
    }

    /** What a model that does not always look the same is for this effect: what it was when that first asked for it. */
    public IModelSource taken(IModelSource source) {
        var pose = latestPose();
        if (pose == null) return source;
        var moment = moment(pose);
        var now = models.get(source);
        if (now == null) {
            now = source.taken(moment);
            if (now != source) models.put(source.copy(), now);
        }
        now.shown(moment);
        return now;
    }

    /** The same of one that is taken to pieces: it no longer moves by itself either. */
    public IModelSource still(IModelSource source) {
        var taken = taken(source);
        if (taken.asDynamic() == null) return taken;
        var still = stills.get(source);
        if (still == null) stills.put(source.copy(), still = taken.still());
        return still;
    }

    public double clock() {
        return clock;
    }

    /**
     * Has it take steps of one length whatever the frame rate, so that it always comes out the same; it is then up to a
     * step behind.
     *
     * @param perSecond 0 for as many as there are frames; liquids fall apart in steps longer than {@link #LONGEST_STEP}
     */
    public void setStepRate(double perSecond) {
        boolean flows = program.systems().stream().anyMatch(system -> LiquidData.of(system.system()) != null);
        fixedStep = perSecond <= 0 ? 0 : flows ? Math.min(1 / perSecond, LONGEST_STEP) : 1 / perSecond;
    }

    /** Has listeners not hear of what happens from here on, while an effect only catches up with a moment. */
    public void setSilent(boolean silent) {
        this.silent = silent;
    }

    /** The share of the births its graph asks for that it gets from here on. */
    public void setDetail(float detail) {
        this.detail = detail;
    }

    /** From the camera: with more particles about than the player allows for, the farthest effects go short first. */
    public void setDistance(double distance) {
        this.distance = distance;
    }

    public double distance() {
        return distance;
    }

    /**
     * Moves the effect on to {@code time} seconds after its reset, where it will be at {@code pose}. In between it is
     * on the straight way there from where it was. A time already reached changes nothing.
     */
    public void advance(double time, VFXPose pose, boolean spawning) {
        if (closed || broken || program.systems().isEmpty()) return;
        if (this.pose == null) this.pose = pose;
        double total = time - clock;
        if (total <= 1e-7) return;
        if (spawning) stoppedAt = Double.NaN;
        else if (Double.isNaN(stoppedAt)) stoppedAt = clock;
        if (playback != null) {
            double lately = playback.smokes() ? Math.min(total, VFXPlayback.SMOKE_MEMORY) : total;
            int moments = playback.smokes() ? Math.max((int) Math.ceil(lately / LONGEST_STEP - 1e-4), 1) : 1;
            playback.moveTo(time, pose, spawning, silent);
            step(pose, moments, lately / moments, time, 1, spawning);
            return;
        }
        if (stepCount == 0) beginning = time;
        int count;
        double duration, end = time;
        if (fixedStep > 0) {
            duration = fixedStep;
            int due = (int) Math.min(total / duration + 1e-4, Integer.MAX_VALUE);
            end = Math.min(time, clock + due * duration);
            count = Math.min(due, MOST_STEPS_AT_ONCE);
        } else {
            count = Mth.clamp((int) Math.ceil(total / LONGEST_STEP - 1e-4), 1, MOST_STEPS_AT_ONCE);
            duration = Math.min(total, count * LONGEST_STEP) / count;
        }
        if (clock < beginning) end = Math.min(end, clock + count * duration);
        if (count > 0) step(pose, count, duration, end, (end - clock) / total, spawning);
        if (spawning) {
            stoppedAfter = -1;
        } else if (stoppedAfter < 0) {
            stoppedAfter = stepCount;
        }
    }

    /** Has the next step begin at {@code pose}, for an effect that was moved while it stood still. */
    public void relocate(VFXPose pose) {
        // the particles still count from the old origin
        if (this.pose != null) this.pose = pose.from(this.pose.origin());
    }

    /** @param share how much of the way to {@code pose} the steps go */
    private void step(VFXPose pose, int count, double duration, double end, double share, boolean spawning) {
        double start = end - duration * count;
        var shift = VFXPose.offset(this.pose.origin(), pose.origin());
        var from = this.pose.from(pose.origin());
        var before = from;
        for (int i = 1; i <= count; i++) {
            var after = i == count && share >= 1 ? pose : from.towards(pose, (float) (share * i / count));
            var velocity = after.localToWorld().getTranslation(new Vector3f())
                    .sub(before.localToWorld().getTranslation(new Vector3f())).div((float) duration);
            double at = start + duration * i;
            var step = new Step((float) duration, (float) at, after, before, i == 1 && playback == null ? shift : new Vector3f(), velocity, spawning,
                    stepCount++, values(), silent, detail, stopped(at));
            if (playback == null) steps.add(step);
            else playback.add(step, at);
            before = after;
        }
        this.pose = before;
        clock = end;
        VFXScheduler.enqueue(this);
    }

    private float stopped(double time) {
        return Double.isNaN(stoppedAt) ? 0 : (float) Math.max(time - stoppedAt, 0);
    }

    /** Where the last step that ran left the effect; world-space positions count from its origin. */
    @Nullable
    public VFXPose latestPose() {
        return latest == null ? null : latest.pose();
    }

    /** Particles alive in all its systems, a few frames ago. */
    public int alive() {
        int alive = 0;
        for (var system : systems.all) {
            alive += system.alive;
        }
        return alive;
    }

    /** No particle is left and none will come, going by what the GPU has reported. */
    public boolean isOver() {
        if (broken || program.systems().isEmpty()) return true;
        boolean smoking = systems.all.stream().anyMatch(SystemState::isSmoking);
        // particles that are still there at its end are cut off, and so is what they feed
        if (playback != null) return playback.isOver() && (!smoking || alive() > 0);
        if (smoking) return false;
        if (systems.all.isEmpty() || resetPending || systems.events.hasMail()) return false;
        for (var system : systems.all) {
            boolean stopped = stoppedAfter >= 0 && system.stepsSeen >= stoppedAfter;
            // the cells of a grid only end with it
            boolean left = system.alive > 0 && system.program.system().grid() == null;
            if (left || system.stepsSeen <= busyUntil || !(system.finished || stopped)) return false;
            // its last particles may have asked for births that only come with the next step
            if (system.program.system().looped() && system.bornSince) return false;
        }
        return true;
    }

    /** Whether births go on without an end, or its cells do. */
    public boolean isEndless() {
        return !isOver() && systems.all.stream().noneMatch(system -> system.finished && system.program.system().slots() > 1 && system.program.system().grid() == null);
    }

    int generation() {
        return generation;
    }

    boolean looksNow(int interval) {
        if (latest == null || latest.index < nextLook) return false;
        nextLook = latest.index + interval;
        return true;
    }

    boolean isBroken() {
        return broken;
    }

    /** It is over then, until it is reset. */
    void fail(RuntimeException why) {
        if (broken) return;
        broken = true;
        steps.clear();
        Photon.LOGGER.error("A GPU effect had to stop", why);
    }

    /** Has it find out what each of its systems costs, or stop doing so. */
    public void setMeasured(boolean measured) {
        this.measured = measured;
        for (var system : systems.all) {
            if (measured != (system.meter != null)) system.meter = measured ? new VFXMeter() : null;
        }
    }

    void allocate(GpuDevice device) {
        if (!systems.all.isEmpty()) return;
        try {
            for (var system : program.systems()) {
                systems.all.add(new SystemState(device, this, system, sparing ? SmokeBudget.detail() : 1));
            }
            for (var system : systems.all) for (var output : system.program.system().outputs()) {
                if (output.feeds() >= 0) systems.all.get(output.feeds()).smokes.stream().findFirst().ifPresent(smoke -> smoke.feed(system, output));
            }
            setMeasured(measured);
            systems.events.allocate(device);
            if (!sparing) return;
            VFXBudget.add(this);
            for (var system : systems.all) if (!system.smokes.isEmpty()) system.smokeMeter = new VFXMeter(0.75);
        } catch (RuntimeException e) {
            systems.close();
            throw e;
        }
    }

    EventBox events() {
        return systems.events;
    }

    /**
     * Has {@code count} particles born where the graph waits for an event of that name, with the next step.
     *
     * @param position in the world; null for where the effect is
     * @param values   what they can read as their source, by attribute name; directions along the world's axes
     * @return whether the graph has such an event
     */
    public boolean send(String event, int count, @Nullable Vector3d position, Map<String, Object> values) {
        if (closed || playback != null || !systems.events.send(event, count, position, values)) return false;
        busyUntil = stepCount + 1;
        return true;
    }

    /** Has {@code listener} told about the graph's output events of that name, on the render thread. */
    public void listen(String event, Consumer<VFXEvent> listener) {
        listeners.computeIfAbsent(event, name -> new ArrayList<>()).add(listener);
    }

    /** @param value null goes back to the graph's */
    public void set(String variable, @Nullable Object value) {
        if (value == null) {
            values.remove(variable);
        } else {
            values.put(variable, value);
        }
    }

    /** Null while it goes by the graph. */
    @Nullable
    public Object value(String variable) {
        return values.get(variable);
    }

    public void clearValues() {
        values.clear();
    }

    /** The same map as before as long as nothing changed. */
    Map<String, Object> values() {
        if (!taken.equals(values)) taken = Map.copyOf(values);
        return taken;
    }

    void writeVariables(Std140Layout block, ByteBuffer target, int base, Map<String, Object> values) {
        var inputs = program.compiled().inputs();
        program.compiled().writeTuned(block, target, base);
        inputs.variableDefaults().forEach((name, components) -> block.put(target, base, name, components));
        values.forEach((variable, value) -> {
            var field = inputs.variableFields().get(variable);
            if (field != null) block.put(target, base, field.name(), GlslFormat.components(value, field.type()));
        });
    }

    SamplerDefault texture(String sampler) {
        var inputs = program.compiled().inputs();
        for (var entry : inputs.variableSamplers().entrySet()) {
            if (!entry.getValue().equals(sampler)) continue;
            var own = SamplerDefault.of(values.get(entry.getKey()));
            if (own != null) return own;
        }
        return Objects.requireNonNullElseGet(inputs.samplerDefaults().get(sampler), SamplerDefault::missing);
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        steps.clear();
        listeners.clear();
        host = VFXHost.NOWHERE;
        VFXBudget.remove(this);
        VFXScheduler.forget(this);
        systems.close();
    }
}
