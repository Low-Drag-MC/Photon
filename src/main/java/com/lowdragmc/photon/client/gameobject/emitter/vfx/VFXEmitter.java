package com.lowdragmc.photon.client.gameobject.emitter.vfx;

import com.google.common.collect.MapMaker;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib2.utils.virtuallevel.DummyWorld;
import com.lowdragmc.photon.PhotonConfig;
import com.lowdragmc.photon.client.PhotonIcons;
import com.lowdragmc.photon.client.PhotonParticleManager;
import com.lowdragmc.photon.client.compat.iris.IrisCompat;
import com.lowdragmc.photon.client.fx.FXRuntime;
import com.lowdragmc.photon.client.fx.PreloadContext;
import com.lowdragmc.photon.client.fx.timeline.AnimatedPropertyType;
import com.lowdragmc.photon.client.fx.timeline.property.ColorPropertyType;
import com.lowdragmc.photon.client.fx.timeline.property.ConfigPropertyType;
import com.lowdragmc.photon.client.fx.timeline.property.ConfigValueType;
import com.lowdragmc.photon.client.gameobject.FXObject;
import com.lowdragmc.photon.client.gameobject.FXObjectType;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.RuntimeBinding;
import com.lowdragmc.photon.client.gameobject.emitter.Emitter;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.RenderPassPipeline;
import com.lowdragmc.photon.client.light.DynamicLightManager;
import com.lowdragmc.photon.client.light.LightProvider;
import com.lowdragmc.photon.client.light.LightSink;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.render.Eye;
import com.lowdragmc.photon.client.vfx.render.Measured;
import com.lowdragmc.photon.client.vfx.render.ObjectFrame;
import com.lowdragmc.photon.client.vfx.render.ShadowCaster;
import com.lowdragmc.photon.client.vfx.render.VFXBounds;
import com.lowdragmc.photon.client.vfx.render.VFXOutputDraw;
import com.lowdragmc.photon.client.vfx.render.VFXOutputPass;
import com.lowdragmc.photon.client.vfx.render.VFXOutputLights;
import com.lowdragmc.photon.client.vfx.render.VFXOutputLiquid;
import com.lowdragmc.photon.client.vfx.render.VFXOutputSmoke;
import com.lowdragmc.photon.client.vfx.render.WorldHaze;
import com.lowdragmc.photon.client.vfx.runtime.VFXEvent;
import com.lowdragmc.photon.client.vfx.runtime.VFXHost;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import com.lowdragmc.photon.client.vfx.runtime.VFXPose;
import com.lowdragmc.photon.client.vfx.runtime.VFXPrograms;
import com.lowdragmc.photon.client.vfx.runtime.VFXScheduler;
import com.lowdragmc.photon.client.vfx.smoke.SmokeGrid;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import lombok.Getter;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.Util;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * The simulation follows the frames, not the ticks: a frame moves it on to exactly the moment it shows. Ticks only
 * leave notes of when and where they were, for the time no frame looked, and for seeking.
 */
public class VFXEmitter extends Emitter implements WorldHaze.Source {
    private static final String VARIABLE_PREFIX = "variables.";
    /** Frames without it, after which nobody seems to be looking. */
    private static final int UNSEEN = 3;
    /** Ticks it waits for a frame at most. */
    private static final int LONGEST_WAIT = 40;
    /** Milliseconds a preload that has to be done at once waits for a volume. */
    private static final int LONGEST_AWAITED = 10_000;
    /** An effect that begins outside of the shadow map, by that many blocks at the most, may reach into it. */
    private static final float LARGEST_CASTER = 64;
    /** Those with an instance. By identity. */
    private static final Set<VFXEmitter> PLAYING = Collections.newSetFromMap(new MapMaker().weakKeys().makeMap());

    @LDLRegisterClient(name = "vfx_emitter", registry = "photon:fx_object")
    public static final FXObjectType TYPE = new FXObjectType() {
        @Override
        public IFXObject create() {
            return new VFXEmitter();
        }

        @Override
        public IGuiTexture icon() {
            return PhotonIcons.VFX_GRAPH;
        }

        @Override
        public List<RuntimeBinding> runtimeBindings() {
            return RUNTIME_BINDINGS;
        }

        @Override
        public List<AnimatedPropertyType> animatableProperties(FXObject target) {
            var entry = target instanceof VFXEmitter emitter ? VFXPrograms.get(emitter.config.getGraph()) : null;
            if (entry == null) return animatableProperties();
            var properties = new ArrayList<>(animatableProperties());
            for (var declaration : entry.graph().graphModel.getGraphVariableModels()) {
                var type = declaration == null ? null : VFXVariableSlot.typeOf(declaration.getDataTypeHandle());
                if (type == null) continue;
                var binding = variableBinding(declaration.getName(), type);
                properties.add(type == ConfigValueType.COLOR ? ColorPropertyType.fromBinding(binding)
                        : ConfigPropertyType.fromBinding(binding));
            }
            return properties;
        }

        @Override
        @Nullable
        public RuntimeBinding resolveRuntimeBinding(FXObject target, String path) {
            return resolveRuntimeBinding(target, path, null);
        }

        @Override
        @Nullable
        public RuntimeBinding resolveRuntimeBinding(FXObject target, String path, @Nullable ConfigValueType wanted) {
            if (!path.startsWith(VARIABLE_PREFIX)) return super.resolveRuntimeBinding(target, path);
            var graph = target instanceof VFXEmitter emitter ? emitter.config.getGraph() : null;
            var entry = wanted == null ? VFXPrograms.get(graph) : VFXPrograms.ask(graph);
            if (entry == null) return null;
            var name = path.substring(VARIABLE_PREFIX.length());
            if (entry.isUnderWay()) return variableBinding(name, wanted);
            for (var declaration : entry.graph().graphModel.getGraphVariableModels()) {
                if (declaration == null || !declaration.getName().equals(name)) continue;
                var type = VFXVariableSlot.typeOf(declaration.getDataTypeHandle());
                return type == null ? null : variableBinding(name, type);
            }
            return null;
        }
    };

    public static final List<RuntimeBinding> RUNTIME_BINDINGS = List.of(
            new RuntimeBinding("duration", "ParticleConfig.duration", ConfigValueType.INT,
                    o -> ((VFXEmitter) o).runtime.duration),
            new RuntimeBinding("looping", "ParticleConfig.looping", ConfigValueType.BOOL,
                    o -> ((VFXEmitter) o).runtime.looping),
            new RuntimeBinding("startDelay", "ParticleConfig.startDelay", ConfigValueType.INT,
                    o -> ((VFXEmitter) o).runtime.startDelay));

    private static RuntimeBinding variableBinding(String name, ConfigValueType type) {
        return new RuntimeBinding(VARIABLE_PREFIX + name, name, type, o -> ((VFXEmitter) o).runtime.variable(name, type));
    }

    private record Sent(String event, int count, @Nullable Vector3d position, Map<String, Object> values) {
    }

    private record Moment(double time, VFXPose pose, boolean spawning, Map<String, Object> values) {
    }

    @Getter
    @Persisted(subPersisted = true)
    protected final VFXConfig config;
    @Getter
    private final VFXRuntime runtime;

    @Nullable
    private VFXPrograms.Entry entry;
    /** Played whatever the config says, to be recorded: see {@link #rehearse}. */
    @Nullable
    private VFXPrograms.Entry rehearsed;
    @Nullable
    private VFXInstance instance;
    /** What its poses count from. */
    @Nullable
    private Vector3d origin;
    private final List<VFXOutputDraw> draws = new ArrayList<>();
    private final List<ShadowCaster> casters = new ArrayList<>();
    private final List<VFXOutputLights> lights = new ArrayList<>();
    private final List<VFXOutputLights> hazes = new ArrayList<>();
    private final List<VFXOutputSmoke> smokes = new ArrayList<>();
    private final List<VFXOutputLiquid> liquids = new ArrayList<>();
    // one instance: the manager holds it weakly and removes it by identity
    private final LightProvider lightProvider = this::submitLights;
    @Nullable
    private Level lightLevel;
    private boolean restart = true;
    /** The age the current instance began at: a graph saved while it plays starts over. */
    private float startedAt;
    /** Seconds it stood still because nobody looked. */
    private double paused;
    private float delayed;
    private final ArrayDeque<Moment> moments = new ArrayDeque<>();
    private int seenAt = VFXScheduler.frames();
    /** From the camera it was last looked at with. */
    private double distance;
    @Nullable
    private VFXBounds bounds;
    private boolean measured;
    private float shownPartialTicks;
    @Nullable
    private SolidOutputs solid;
    private boolean drawsSolid;
    /** The frame in which {@link #solid} drew its outputs. */
    private int solidAt = -1;
    /** Waiting for the next step: there may be no instance yet. */
    private final List<Sent> sent = new ArrayList<>();
    private final Map<String, List<Consumer<VFXEvent>>> listeners = new HashMap<>();
    /** Events the config's reactions are told of. They come during a frame and wait for the next tick. */
    private final Set<String> heard = new HashSet<>();
    private final List<VFXEvent> reported = new ArrayList<>();
    /** Effects its reactions started, which must not outlive it for ever. */
    private final List<FXRuntime> spawned = new ArrayList<>();

    public VFXEmitter() {
        this(new VFXConfig());
    }

    public VFXEmitter(VFXConfig config) {
        this.config = config;
        this.runtime = new VFXRuntime(config, this::amend);
    }

    @Override
    public IGuiTexture getIcon() {
        return PhotonIcons.VFX_GRAPH;
    }

    @Override
    public FXObjectType getFXObjectType() {
        return TYPE;
    }

    @Override
    public VFXEmitter shallowCopy() {
        return new VFXEmitter(config);
    }

    @Override
    public void buildConfigurator(ConfiguratorGroup father) {
        super.buildConfigurator(father);
        config.buildConfigurator(father);
    }

    @Override
    public void preload(PreloadContext context) {
        context.onRenderThread(() -> {
            context.whenReady(this::isRead, () -> {
                preloadMaterials(context);
                for (var event : toldEvents()) for (var reaction : event.reactions().source()) reaction.getAction().preload(context);
            });
            context.whenReady(() -> config.getCache().isReady() & isBuilt(), () -> {
                await(config.getCache()::isReady);
                preloadOutputs(context);
            });
            context.whenReady(this::hasData, () -> {
                await(this::hasData);
                config.getCache().preload();
            });
        });
        for (var reaction : config.getReactions()) reaction.getAction().preload(context);
        context.afterwards(() -> config.setWarm(program()));
    }

    /** Begun with next to the kernels, as the driver takes about as long for them. */
    private void preloadMaterials(PreloadContext context) {
        var current = program();
        if (current == null) return;
        for (var system : current.program().compiled().systems()) for (var output : system.outputs()) {
            // another model may ask for another shader
            if (hasDraw(output.shape()) && output.mesh() == null) new VFXOutputPass(runtime.output(output), output).preload(context, false, false);
        }
    }

    private void preloadOutputs(PreloadContext context) {
        if (!resolve(false)) return;
        var program = entry.program();
        for (var draw : draws) {
            draw.pass().preload(context, false, false);
            draw.preload(context);
        }
        if (IrisCompat.isUsingShaderPack()) for (var caster : casters) caster.preload(context);
        for (var light : lights) context.onRenderThread(light::preload);
        for (var haze : hazes) context.onRenderThread(haze::preload);
        for (var smoke : smokes) context.onRenderThread(smoke::preload);
        for (var liquid : liquids) context.onRenderThread(liquid::preload);
        for (var system : program.systems()) for (var output : system.system().outputs()) {
            if (output.feeds() >= 0) context.onRenderThread(() -> SmokeGrid.preload(system, output));
        }
        context.onRenderThread(() -> context.whenReady(program::isReady, program::require));
    }

    // ---- the effect behind it ----------------------------------------------------------------

    /** Frees what emitters hold that the particle engine dropped without a word, as it does when the level changes. */
    public static void releaseDiscarded() {
        for (var emitter : PLAYING) {
            if (emitter.isDiscarded() && emitter.instance != null && !emitter.instance.systems().isEmpty()) emitter.release();
        }
    }

    /** Whether it is an object somebody has put there, rather than a look at its graph. */
    protected boolean isOfScene() {
        return true;
    }

    /** One of those that play with {@code config} right now. The preview of a graph may do so as well, and is another effect. */
    @Nullable
    static VFXInstance playing(VFXConfig config) {
        for (var emitter : PLAYING) {
            if (emitter.isOfScene() && emitter.config == config && emitter.hasBegun()) return emitter.instance;
        }
        return null;
    }

    /** Null while there is nothing to run: the graph is missing or broken, or the effect is over. */
    @Nullable
    public VFXInstance instance() {
        return instance;
    }

    public List<VFXOutputDraw> draws() {
        return draws;
    }

    public List<VFXOutputLights> lights() {
        return lights;
    }

    public List<VFXOutputSmoke> smokes() {
        return smokes;
    }

    public List<VFXOutputLiquid> liquids() {
        return liquids;
    }

    /** Null for nothing to play; another entry than before starts it over. */
    @Nullable
    protected VFXPrograms.Entry program() {
        return VFXPrograms.ask(config.getGraph());
    }

    /**
     * From here on it simulates {@code entry} in full: without a cache, and without what is saved for the sake of
     * performance.
     */
    public void rehearse(VFXPrograms.Entry entry) {
        rehearsed = entry;
    }

    /** How far into the last tick {@code seconds} after its start are; not a number while that tick is yet to come. */
    public float partialTicksAt(double seconds) {
        double ahead = hasBegun() ? (time(ageF) - seconds) * 20 : -1;
        return ahead < -1e-4 ? Float.NaN : (float) Mth.clamp(1 - ahead / tickTotalDt, 0, 1);
    }

    @Nullable
    private VFXPrograms.Entry played() {
        return entry != null ? entry : program();
    }

    /** Whether what it is to play is still being built. */
    private boolean isWaiting() {
        return instance == null && rehearsed == null && !isPlayable(program());
    }

    private boolean isPlayable(@Nullable VFXPrograms.Entry current) {
        return current == null || current.program().isReady() & config.isWarm(current, this::shallowCopy) & current.program().compiled().hasData(runtime::value)
                & config.getCache().isReady();
    }

    private boolean isRead() {
        var current = program();
        return current == null || !current.isUnderWay();
    }

    private boolean isBuilt() {
        var current = program();
        return current == null || current.program().isReady();
    }

    private boolean hasData() {
        var current = program();
        return current == null || !current.isUnderWay() && current.program().compiled().hasData(runtime::value) & config.getCache().isReady();
    }

    /** Does nothing unless nobody has waited so far. */
    private static void await(BooleanSupplier ready) {
        long since = Util.getMillis();
        while (!ready.getAsBoolean() && Util.getMillis() - since < LONGEST_AWAITED) LockSupport.parkNanos(200_000);
    }

    /** Whether it has been removed before it began, and would never come to an end. */
    private boolean isTooLate() {
        if (!removed || instance != null) return false;
        var current = moments.isEmpty() ? null : played();
        return current == null || !current.program().compiled().particlesDie();
    }

    /**
     * Brings {@link #instance} in line with the graph as it is saved now.
     *
     * @param prepares whether its outputs are made ready to draw, all at once
     */
    private boolean resolve(boolean prepares) {
        var current = rehearsed != null ? rehearsed : program();
        // it goes on with what it has until the new one is there
        if (instance != null && current != entry && !isPlayable(current)) current = entry;
        var cache = rehearsed != null ? null : instance != null && !config.getCache().isReady() ? instance.cache() : config.getCache().load();
        if (current != entry || instance == null || cache != instance.cache()) {
            boolean replaced = entry != null && (current != entry || instance != null);
            var waited = replaced ? List.<Moment>of() : List.copyOf(moments);
            release();
            entry = current;
            // the preview of the editor says it on the canvas
            if (!(getLevel() instanceof DummyWorld)) config.sayProblems(current);
            if (current == null || current.program().systems().isEmpty()) return false;
            moments.addAll(waited);
            instance = new VFXInstance(current.program(), cache);
            if (rehearsed != null) instance.neverSpare();
            PLAYING.add(this);
            instance.setHost(new Host());
            for (var event : listeners.entrySet()) {
                event.getValue().forEach(listener -> instance.listen(event.getKey(), listener));
            }
            var systems = current.program().systems();
            for (int i = 0; i < systems.size(); i++) {
                for (var output : systems.get(i).system().outputs()) {
                    if (output.shape() == CompiledVFX.Shape.LIGHT) lights.add(new VFXOutputLights(instance, i, output));
                    if (output.shape() == CompiledVFX.Shape.HAZE) hazes.add(new VFXOutputLights(instance, i, output));
                }
            }
            createDraws(prepares);
            restart = true;
            startedAt = replaced ? ageF : 0;
        } else if (draws.stream().anyMatch(draw -> draw.renderer() != runtime.output(draw.output()))
                || smokes.stream().anyMatch(smoke -> smoke.renderer() != runtime.output(smoke.output()))
                || liquids.stream().anyMatch(liquid -> liquid.renderer() != runtime.output(liquid.output()))) {
            createDraws(prepares);
        }
        if (restart) {
            restart = false;
            paused = 0;
            if (bounds != null) bounds.clear();
            instance.reset(config.isAutoRandomSeed() ? getRandomSource().nextInt() : (int) config.getRandomSeed());
        }
        return true;
    }

    /** The others are drawn in ways of their own, or are not seen at all. */
    private static boolean hasDraw(CompiledVFX.Shape shape) {
        return switch (shape) {
            case LIGHT, FEED, HAZE, SMOKE, LIQUID -> false;
            default -> true;
        };
    }

    private void createDraws(boolean prepares) {
        closeDraws();
        var systems = entry.program().systems();
        for (int i = 0; i < systems.size(); i++) {
            for (var output : systems.get(i).system().outputs()) {
                switch (output.shape()) {
                    case LIGHT, FEED, HAZE -> { }
                    case SMOKE -> smokes.add(new VFXOutputSmoke(instance, i, output, runtime.output(output), this));
                    case LIQUID -> liquids.add(new VFXOutputLiquid(instance, i, output, runtime.output(output), this));
                    default -> {
                        draws.add(new VFXOutputDraw(instance, i, output, runtime.output(output), this));
                        if (output.shadow()) casters.add(new ShadowCaster(instance, i, output, runtime.output(output), this));
                    }
                }
            }
        }
        // opaque first, they hide what is behind them
        draws.sort((a, b) -> Boolean.compare(a.renderer().drawsTranslucent(), b.renderer().drawsTranslucent()));
        if (prepares) draws.forEach(VFXOutputDraw::preload);
    }

    private void closeDraws() {
        draws.forEach(VFXOutputDraw::close);
        draws.clear();
        casters.forEach(ShadowCaster::close);
        casters.clear();
        liquids.forEach(VFXOutputLiquid::close);
        liquids.clear();
        smokes.clear();
    }

    private final class Host implements VFXHost {
        @Override
        @Nullable
        public Level level() {
            return getLevel();
        }

        @Override
        public Iterable<? extends IFXObject> objects() {
            return getScene() instanceof FXRuntime effect ? effect.reachableObjects() : List.of();
        }

        @Override
        @Nullable
        public Entity owner() {
            var executor = getEffectExecutor();
            return executor == null ? null : executor.owner();
        }
    }

    void release() {
        closeDraws();
        lights.forEach(VFXOutputLights::close);
        lights.clear();
        hazes.forEach(VFXOutputLights::close);
        hazes.clear();
        registerLights(null);
        if (bounds != null) bounds.close();
        bounds = null;
        heard.clear();
        moments.clear();
        if (instance != null) instance.close();
        instance = null;
        PLAYING.remove(this);
    }

    /** Between a reset and the next tick the instance still has what was there before. */
    private boolean hasBegun() {
        return instance != null && !restart;
    }

    private double time(float age) {
        return Math.max(0, age - startedAt + (rehearsed != null ? 0 : config.getPrewarm())) / 20.0 - paused;
    }

    private VFXPose pose() {
        // the origin of an effect can be thousands of blocks away
        var pose = VFXPose.near(fxLocalToWorld(), getFxOrigin(new Vector3d()), origin);
        origin = pose.origin();
        return pose;
    }

    private boolean isSpawning() {
        return !removed;
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTicks) {
        look(camera);
        super.render(buffer, camera, partialTicks);
    }

    private void look(Camera camera) {
        var eye = camera.getPosition();
        distance = getWorldPosition(new Vector3d()).distance(eye.x, eye.y, eye.z);
    }

    /** Too far away to be drawn: it goes on as if nobody looked. */
    private boolean isBeyond() {
        return rehearsed == null && config.getDetail().hides(distance);
    }

    // ---- time --------------------------------------------------------------------------------

    @Override
    protected void onTickBegin() {
        super.onTickBegin();
        react();
        // the last tick it gets: what is over is no longer alive, and is not updated again
        if (removed && instance != null && isDone()) release();
        if (instance == null) return;
        boolean unseen = VFXScheduler.frames() - seenAt > UNSEEN;
        // a level of an editor has a camera of its own, which is not at hand here
        if (unseen && getLevel() == Minecraft.getInstance().level) look(Minecraft.getInstance().gameRenderer.getMainCamera());
        if (unseen && config.isPauseUnseen() && rehearsed == null && isLooping() && !removed && instance.clock() > 0) {
            standStill();
        } else if (unseen || moments.size() >= LONGEST_WAIT) {
            // nobody looks any more: the simulation has to come along without a frame to lead it. Many ticks alone are
            // only a slow frame, which will want to do them itself, with the picture there for what looks at it
            catchUp();
        }
    }

    /** Lets the time since its last step go by without it, and what was sent meanwhile get lost. */
    private void standStill() {
        moments.clear();
        sent.clear();
        paused += Math.max(0, time(ageF) - instance.clock());
        instance.relocate(pose());
    }

    /** What code sets before anything has happened counts from the very beginning. */
    private void amend() {
        if (moments.size() != 1 || hasBegun() && instance.clock() > 0) return;
        var first = moments.remove();
        moments.add(new Moment(first.time, first.pose, first.spawning, runtime.set()));
    }

    private void catchUp() {
        for (Moment moment; (moment = moments.poll()) != null; ) {
            advance(moment);
        }
    }

    @Override
    protected void update(float dt) {
        if (delayed < runtime.startDelay.get()) {
            delayed += dt;
            return;
        }
        super.update(dt);
        // a removed one that has nothing left has let go of its buffers already
        boolean over = isTooLate();
        if (!over && isWaiting()) {
            // to be made up for once it can play
            if (moments.size() < LONGEST_WAIT) moments.add(new Moment(time(ageF), pose(), isSpawning(), runtime.set()));
            return;
        }
        if (over || !resolve(true)) {
            remove();
            return;
        }
        registerLights(lights.isEmpty() && hazes.isEmpty() ? null : getLevel());
        placeSolid();
        moments.add(new Moment(time(ageF), pose(), isSpawning(), runtime.set()));
        // a replay gives no frames, and what else moves in it has to be met where it was
        if (PhotonParticleManager.isFastSimulation()) catchUp();
        config.getCull().played(this, dt, getStartDelay() + getLifetime());
        if (isDone()) {
            config.getCull().over(this);
            remove(false);
            release();
        }
    }

    @Override
    public void updateFrame(float partialTicks) {
        super.updateFrame(partialTicks);
        if (!isActive() || !hasBegun() || isBeyond() || moments.isEmpty() && instance.latestPose() == null) return;
        seenAt = VFXScheduler.frames();
        shownPartialTicks = partialTicks;
        float tick = tickTotalDt;
        double now = time(Math.max(startedAt, ageF - (1 - partialTicks) * tick));
        var values = runtime.set();
        for (Moment moment; (moment = moments.peek()) != null && moment.time <= now; moments.poll()) {
            // at a normal frame rate the way is short enough to go straight
            if (now - instance.clock() > tick * 1.05 / 20) advance(moment);
            // a frame right at the end of a tick does not know yet what the next one sets
            if (moment.time > now - 1e-6) values = moment.values;
        }
        advance(new Moment(now, pose(), isSpawning(), values));
        lights.forEach(VFXOutputLights::request);
        hazes.forEach(VFXOutputLights::request);
    }

    private void advance(Moment to) {
        if (instance == null) return;
        runtime.feed(instance, to.values);
        instance.setStepRate(config.getStepRate());
        instance.setSilent(PhotonParticleManager.isFastSimulation());
        instance.setDistance(distance);
        instance.setDetail(rehearsed != null ? 1 : (float) (config.getDetail().births(distance) * PhotonConfig.INSTANCE.gpuParticleDensity.get()));
        if (heard.isEmpty()) {
            for (var reaction : config.getReactions()) reaction.getAction().warm();
            for (var event : toldEvents()) for (var reaction : event.reactions().source()) reaction.getAction().warm();
        }
        for (var reaction : config.getReactions()) {
            if (heard.add(reaction.getEvent())) instance.listen(reaction.getEvent(), reported::add);
        }
        for (var event : toldEvents()) {
            if (!event.reactions().source().isEmpty() && heard.add(event.name())) instance.listen(event.name(), reported::add);
        }
        for (var event : sent) instance.send(event.event, event.count, event.position, event.values);
        sent.clear();
        instance.advance(to.time, to.pose, to.spawning);
        if (measured || config.getCull().isRecording() || config.getCull().isEnable() && config.getCull().isAutomatic()) {
            if (bounds == null) bounds = new VFXBounds(instance, this::measured, this::smokes, box -> config.getCull().include(box, transform().scale()));
            bounds.request();
        }
    }

    // ---- events ------------------------------------------------------------------------------

    /**
     * Sends an event into the graph: {@code count} particles are born wherever it waits for one of that name. Nothing
     * happens if it has none, or while this object is not active.
     *
     * @param position in the world; null for where this object is
     * @param values   what the particles can take over, by attribute name, in the attribute's type or as numbers
     *                 and vectors; directions along the world's axes
     */
    public void send(String event, int count, @Nullable Vector3d position, Map<String, Object> values) {
        if (removed || !isActive()) return;
        sent.add(new Sent(event, count, position == null ? null : new Vector3d(position), Map.copyOf(values)));
    }

    public void send(String event, int count) {
        send(event, count, null, Map.of());
    }

    /**
     * Has {@code listener} told what the graph's Output Events of that name report, on the render thread and a few
     * frames late. It stays through restarts and changes of the graph.
     */
    public void listen(String event, Consumer<VFXEvent> listener) {
        listeners.computeIfAbsent(event, name -> new ArrayList<>()).add(listener);
        if (instance != null) instance.listen(event, listener);
    }

    private void react() {
        if (reported.isEmpty()) return;
        var events = List.copyOf(reported);
        reported.clear();
        for (var reaction : List.copyOf(config.getReactions())) reaction.react(this, events);
        for (var told : toldEvents()) for (var reaction : told.reactions().source()) reaction.react(this, told.name(), events);
    }

    /** What its graph reports, with what is to happen then. */
    private List<CompiledVFX.OutputEvent> toldEvents() {
        var played = instance != null ? entry : program();
        return played == null ? List.of() : played.program().compiled().outputEvents();
    }

    public void trackSpawned(FXRuntime effect) {
        spawned.removeIf(other -> !other.isValid());
        spawned.add(effect);
        if (removed) releaseSpawned(false);
    }

    public List<FXRuntime> getSpawned() {
        return Collections.unmodifiableList(spawned);
    }

    /** @param force also those that would come to an end by themselves */
    private void releaseSpawned(boolean force) {
        for (var effect : spawned) {
            if (force) {
                effect.destroy(true);
            } else if (effect.isValid() && effect.loopsForever()) {
                effect.destroy(false);
            }
        }
        spawned.clear();
    }

    /**
     * A signal is an event of its name. Its data may have a {@code count}, a {@code position} from this object, and
     * numbers or lists of numbers for the attributes.
     */
    @Override
    public void onTimelineSignal(String channel, String name, CompoundTag data) {
        var played = played();
        if (removed || !isActive() || played == null || !played.isUnderWay() && !played.program().compiled().hears(name)) return;
        var values = new HashMap<String, Object>();
        Vector3d position = null;
        for (var key : data.getAllKeys()) {
            var value = VFXSignal.value(data.get(key));
            if (key.equals("position") && value instanceof Vector3f at) {
                var pose = pose();
                position = new Vector3d(pose.localToWorld().transformPosition(at)).add(pose.origin());
            } else if (value != null && !key.equals("count")) {
                values.put(key, value);
            }
        }
        send(name, data.contains("count", Tag.TAG_ANY_NUMERIC) ? data.getInt("count") : 1, position, values);
    }

    /** Whether it has nothing left to do: particles, births, or an event that may still come. */
    private boolean isDone() {
        if (instance == null || !instance.isOver() || !sent.isEmpty()) return false;
        boolean listening = !entry.program().compiled().inputEvents().isEmpty() && !removed;
        return !listening || !isLooping() && ageF >= getLifetime();
    }

    @Override
    public void reset() {
        super.reset();
        runtime.clear();
        moments.clear();
        sent.clear();
        reported.clear();
        releaseSpawned(true);
        restart = true;
        startedAt = 0;
        delayed = 0;
        seenAt = VFXScheduler.frames();
    }

    // ---- living and dying --------------------------------------------------------------------

    @Override
    public int getParticleAmount() {
        // the count is a few frames old, so it may say none of an effect that just began
        if (instance == null) return moments.isEmpty() ? 0 : 1;
        return !hasBegun() || isDone() ? 0 : Math.max(1, instance.alive());
    }

    @Override
    public int getLifetime() {
        return runtime.duration.get();
    }

    @Override
    public int getStartDelay() {
        return runtime.startDelay.get();
    }

    @Override
    public boolean isLooping() {
        return runtime.looping.get();
    }

    @Override
    protected void updateOrigin() {
        super.updateOrigin();
        setLifetime(getLifetime());
    }

    @Override
    public void remove(boolean force) {
        super.remove(force);
        releaseSpawned(force);
        // particles without an end of their own would keep it for ever
        var played = entry == null && moments.isEmpty() ? null : played();
        if (force || played != null && !played.program().compiled().particlesDie()) release();
    }

    // ---- drawing -----------------------------------------------------------------------------

    // its own place is among what is translucent: what it draws is not known yet when it gets that

    private void placeSolid() {
        if (draws.stream().allMatch(draw -> draw.renderer().drawsTranslucent())) {
            solid = null;
            return;
        }
        if (solid != null && !solid.isForgotten()) return;
        solid = new SolidOutputs(this);
        if (getLevel() instanceof DummyWorld world) world.getParticleManager().addParticle(solid);
        else Minecraft.getInstance().particleEngine.add(solid);
    }

    /** How fast time goes for what it has set off elsewhere. Once it is gone nothing holds that any more. */
    public double pace() {
        return removed || isDiscarded() ? 1 : timeScale();
    }

    boolean isDrawnBy(SolidOutputs outputs) {
        return solid == outputs && isAlive();
    }

    void renderSolid(VertexConsumer buffer, Camera camera, float partialTicks) {
        drawsSolid = true;
        try {
            render(buffer, camera, partialTicks);
        } finally {
            drawsSolid = false;
        }
    }

    @Override
    public void prepareRenderPass(RenderPassPipeline buffer) {
        if (drawsSolid) solidAt = VFXScheduler.frames();
        if (!isVisible() || !hasBegun() || isBeyond() || draws.isEmpty() && smokes.isEmpty() && liquids.isEmpty()) return;
        var frame = objectFrame();
        for (var draw : draws) {
            boolean here = draw.renderer().drawsTranslucent() ? !drawsSolid : drawsSolid || solidAt != VFXScheduler.frames();
            if (!here) continue;
            draw.frame(frame);
            buffer.pipeQueue(draw.pass(), Collections.singleton(draw), this);
        }
        if (drawsSolid) return;
        for (var liquid : liquids) {
            liquid.frame(frame);
            buffer.pipeQueue(liquid.getRenderType(), Collections.singleton(liquid), this);
        }
        for (var smoke : smokes) {
            smoke.frame(frame);
            buffer.pipeQueue(smoke.getRenderType(), Collections.singleton(smoke), this);
        }
    }

    private ObjectFrame objectFrame() {
        var position = getWorldPosition(new Vector3d());
        return new ObjectFrame(pose(), new Quaternionf(transform().rotation()), new Vector3f(transform().scale()),
                getLightColor(BlockPos.containing(position.x, position.y, position.z)), getT(shownPartialTicks), ageF + shownPartialTicks);
    }

    /**
     * Has all that plays in {@code level} cast its shadows.
     *
     * @param reach how far around the camera the shadow map goes
     */
    public static void castShadows(Level level, Eye light, float reach, ShadowCaster.Map map) {
        for (var emitter : List.copyOf(PLAYING)) {
            if (emitter.casters.isEmpty() || emitter.getLevel() != level || !emitter.isVisible() || !emitter.isActive() || !emitter.hasBegun() || emitter.isBeyond()) continue;
            var at = emitter.getWorldPosition(new Vector3d());
            if (at.distance(light.position().x, light.position().y, light.position().z) > reach + LARGEST_CASTER) continue;
            for (var caster : emitter.casters) caster.draw(light, emitter::objectFrame, map);
        }
    }

    private List<Measured> measured() {
        var all = new ArrayList<Measured>(draws);
        all.addAll(liquids);
        return all;
    }

    private void registerLights(@Nullable Level level) {
        if (level == lightLevel) return;
        if (lightLevel != null) DynamicLightManager.removeProvider(lightLevel, lightProvider);
        if (level != null) DynamicLightManager.addProvider(level, lightProvider);
        if (level == null || hazes.isEmpty()) WorldHaze.remove(this);
        else WorldHaze.add(this, level);
        lightLevel = level;
    }

    private void submitLights(LightSink sink, float partialTicks) {
        if (isShown()) lights.forEach(light -> light.submit(sink));
    }

    private boolean isShown() {
        return isVisible() && isActive() && hasBegun() && !isBeyond() && !isDiscarded();
    }

    @Override
    public void submitHaze(Consumer<WorldHaze.Haze> sink) {
        if (isShown()) hazes.forEach(haze -> haze.submit(sink));
    }

    /** Around all it draws, for an editor. Null while that is not known, which takes some frames. */
    @Nullable
    public AABB measure() {
        measured = true;
        return bounds == null ? null : bounds.box(pose());
    }

    @Override
    @Nullable
    public AABB getCullBox(float partialTicks) {
        var cull = config.getCull();
        if (!cull.isEnable()) return null;
        if (!cull.isAutomatic() || cull.isRecording()) return cull.getCullAABB(this, partialTicks);
        return bounds == null ? null : bounds.box(pose());
    }
}
