package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.math.GradientColor;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.fx.FXHelper;
import com.lowdragmc.photon.client.fx.FXRuntime;
import com.lowdragmc.photon.client.fx.IEffectExecutor;
import com.lowdragmc.photon.client.gameobject.emitter.data.EmissionSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.SubEmittersSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.fixer.V6ToV7Phase1Fix;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.RandomConstant;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.Gradient;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.Curve;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.ECBCurves;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.Sphere;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.gui.editor.FXProject;
import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import jdk.jfr.Recording;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.Relative;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Vector3f;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Steady-state particle cost in the real client: each case emits one effect into the vanilla particle engine at a
 * fixed spot in front of a fixed camera, ticks the engine by hand for the tick numbers and reads the translucent
 * frame from its start to the translucent particle stage, where Photon's translucent drain has run (no improved
 * transparency) for the render numbers: 26.1 extracts particles ahead of the frame graph, so the window starts with the
 * frame, not at a level stage, and its numbers are not 1.21's. Code-built effects are also saved as .fx fixtures under
 * {@code java.io.tmpdir/photon_particle_bench/v<version>/}; a newer tree replays an older tree's fixtures through
 * the datafixer as the "old save" rows. Env: {@code PHOTON_BENCH_CASES} (comma-separated label filters),
 * {@code PHOTON_BENCH_JFR} (directory: one recording per case).
 */
@LDLRegisterClient(name = "particle_perf_bench", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class ParticlePerfBenchScenario implements UIScenario {
    static final int LIFETIME = 40;
    static final int SETTLE_TICKS = 100;
    static final int MEASURED_TICKS = 120;
    static final int WARM_FRAMES = 30;
    static final int MEASURED_FRAMES = 120;
    static final Identifier SUB_FX = Identifier.fromNamespaceAndPath("photon", "perf_bench_sub");
    static final Path FIXTURES = Path.of(System.getProperty("java.io.tmpdir"), "photon_particle_bench");
    private static final AtomicReference<BlockPos> ORIGIN = new AtomicReference<>();
    private static final List<String> ROWS = new ArrayList<>();
    private static final List<String> TSV = new ArrayList<>();

    enum Workload {
        PLAIN, NOISE, COLLISION, TRAILS, SUB_EMITTERS, INSTANCED_TEXTURE, INSTANCED_KILA;

        String id() {
            return name().toLowerCase();
        }
    }

    record Case(Workload workload, int particles, boolean oldSave) {
        String label() {
            return (oldSave ? "old:" : "") + workload.id() + "_" + particles;
        }
    }

    static final List<Case> CASES = cases();

    private static List<Case> cases() {
        var list = new ArrayList<Case>();
        for (boolean old : new boolean[]{false, true}) {
            for (var w : Workload.values()) {
                int[] sizes = switch (w) {
                    case TRAILS -> new int[]{2_000, 5_000, 20_000};
                    case SUB_EMITTERS -> new int[]{5_000, 20_000};
                    default -> new int[]{5_000, 20_000, 50_000};
                };
                for (int n : sizes) list.add(new Case(w, n, old));
            }
        }
        var filter = System.getenv("PHOTON_BENCH_CASES");
        if (filter == null || filter.isBlank()) return list;
        var keys = filter.split(",");
        return list.stream().filter(c -> {
            for (var key : keys) {
                if (!key.isBlank() && c.label().contains(key.trim())) return true;
            }
            return false;
        }).toList();
    }

    @Override
    public void configure(ScenarioOptions options) {
        options.scenarioTimeoutMs(3_600_000);
        options.defaultTimeoutMs(180_000);
    }

    // ---- render window ----------------------------------------------------------------------------------

    private static boolean listening;
    private static volatile boolean recording;
    private static long windowStart, windowAllocStart;
    private static final DoubleArrayList FRAME_MS = new DoubleArrayList();
    private static final DoubleArrayList FRAME_KB = new DoubleArrayList();

    private static com.sun.management.ThreadMXBean threads() {
        return (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
    }

    private static void onFrameStart(RenderFrameEvent.Pre event) {
        if (!recording) return;
        windowAllocStart = threads().getCurrentThreadAllocatedBytes();
        windowStart = System.nanoTime();
    }

    /** After Photon's own translucent drain, which listens at the default priority. */
    private static void onStage(RenderLevelStageEvent.AfterTranslucentParticles event) {
        if (!recording) return;
        if (windowStart != 0) {
            long now = System.nanoTime();
            FRAME_MS.add((now - windowStart) / 1e6);
            FRAME_KB.add((threads().getCurrentThreadAllocatedBytes() - windowAllocStart) / 1024.0);
            windowStart = 0;
        }
    }

    // ---- scenario ---------------------------------------------------------------------------------------

    @Override
    public void define(ScenarioBuilder s) {
        var restore = new Object[4];
        s.step("set up the client", ctx -> {
                    ROWS.clear();
                    TSV.clear();
                    var options = ctx.mc().options;
                    restore[0] = options.framerateLimit().get();
                    restore[1] = options.enableVsync().get();
                    restore[2] = options.improvedTransparency().get();
                    options.framerateLimit().set(260);
                    options.enableVsync().set(false);
                    ctx.mc().getWindow().updateVsync(false);
                    // 1.21's Fancy: particles straight onto the frame, not through the transparency chain
                    options.improvedTransparency().set(false);
                    HiddenGui.hide(ctx.mc());
                    if (!listening) {
                        listening = true;
                        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, RenderFrameEvent.Pre.class,
                                ParticlePerfBenchScenario::onFrameStart);
                        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false,
                                RenderLevelStageEvent.AfterTranslucentParticles.class, ParticlePerfBenchScenario::onStage);
                    }
                })
                .server("go to the site", sc -> {
                    var origin = LightSite.claim(sc.player());
                    ORIGIN.set(origin);
                    if (sc.player().getAbilities().mayfly) {
                        sc.player().getAbilities().flying = true;
                        sc.player().onUpdateAbilities();
                    }
                    sc.player().teleportTo(sc.level(), origin.getX() + 0.5, origin.getY() + 3, origin.getZ() - 15.5, Set.<Relative>of(), 0, 8, true);
                })
                .serverTicks(20)
                .ticks(10)
                .waitUntil("sections compiled", ctx -> ctx.mc().levelRenderer.hasRenderedAllSections())
                .step("warm the JIT", ctx -> {
                    var warm = new Case(Workload.COLLISION, 20_000, false);
                    var run = start(ctx, warm, false);
                    for (int i = 0; i < 200; i++) Minecraft.getInstance().particleEngine.tick();
                    stop(run);
                    var noise = new Case(Workload.NOISE, 20_000, false);
                    run = start(ctx, noise, false);
                    for (int i = 0; i < 100; i++) Minecraft.getInstance().particleEngine.tick();
                    ctx.put("warm", run);
                })
                .frames(60)
                .step("drop the warm-up", ctx -> stop(ctx.get("warm")));
        for (var c : CASES) {
            measure(s, c);
        }
        s.step("write the table", ParticlePerfBenchScenario::writeTable);
        s.teardown("put everything back", ctx -> {
            recording = false;
            clearEngine();
            cache().remove(SUB_FX);
            var options = ctx.mc().options;
            if (restore[0] != null) {
                options.framerateLimit().set((Integer) restore[0]);
                options.enableVsync().set((Boolean) restore[1]);
                ctx.mc().getWindow().updateVsync((Boolean) restore[1]);
                options.improvedTransparency().set((Boolean) restore[2]);
                HiddenGui.restore(ctx.mc());
            }
        });
        s.teardownServer("put the world back", sc -> LightSite.release(sc.player()));
    }

    /** One live effect plus what a row needs from its setup. */
    record Run(Case c, FXRuntime runtime, ParticleEmitter emitter, long heapBefore) {
    }

    private static void measure(ScenarioBuilder s, Case c) {
        var label = c.label();
        var tickMs = new DoubleArrayList();
        var state = new Object[3];
        s.step("set up " + label, ctx -> {
                    if (c.oldSave() && oldFixture(c) == null) {
                        ctx.log("no older fixture for " + label + ", skipped");
                        state[0] = null;
                        return;
                    }
                    var run = start(ctx, c, true);
                    state[0] = run;
                    var engine = Minecraft.getInstance().particleEngine;
                    for (int i = 0; i < SETTLE_TICKS; i++) engine.tick();
                })
                .step("tick " + label, ctx -> {
                    var run = (Run) state[0];
                    if (run == null) return;
                    var engine = Minecraft.getInstance().particleEngine;
                    System.gc();
                    long heapAfter = usedHeap();
                    int alive = run.emitter().getParticleAmount();
                    var jfr = startJfr();
                    state[2] = jfr;
                    tickMs.clear();
                    long allocBefore = threads().getCurrentThreadAllocatedBytes();
                    for (int i = 0; i < MEASURED_TICKS; i++) {
                        long start = System.nanoTime();
                        engine.tick();
                        tickMs.add((System.nanoTime() - start) / 1e6);
                    }
                    long allocated = threads().getCurrentThreadAllocatedBytes() - allocBefore;
                    state[1] = new long[]{heapAfter, alive, allocated};
                })
                .frames(WARM_FRAMES)
                .step("render " + label, ctx -> {
                    var run = (Run) state[0];
                    if (run == null) return;
                    if (!recording) {
                        FRAME_MS.clear();
                        FRAME_KB.clear();
                        windowStart = 0;
                        recording = true;
                    }
                    if (FRAME_MS.size() < MEASURED_FRAMES) {
                        ctx.repeat("frame " + FRAME_MS.size() + "/" + MEASURED_FRAMES);
                        return;
                    }
                    recording = false;
                    stopJfr((Recording) state[2], label);
                    var stats = (long[]) state[1];
                    int alive = (int) stats[1];
                    double heapPerParticle = alive > 0 ? (stats[0] - run.heapBefore()) / (double) alive : 0;
                    int fxObjects = Minecraft.getInstance().particleEngine.countParticles().isEmpty() ? 0
                            : Integer.parseInt(Minecraft.getInstance().particleEngine.countParticles());
                    var row = "| %s | %d | %d | %.3f | %.3f | %.1f | %.3f | %.3f | %.1f | %.0f |".formatted(
                            label, alive, fxObjects,
                            percentile(tickMs, 0.5), percentile(tickMs, 0.95), stats[2] / 1024.0 / MEASURED_TICKS,
                            percentile(FRAME_MS, 0.5), percentile(FRAME_MS, 0.95), percentile(FRAME_KB, 0.5),
                            heapPerParticle);
                    ROWS.add(row);
                    TSV.add(String.join("\t", label, String.valueOf(alive), String.valueOf(fxObjects),
                            "%.4f".formatted(percentile(tickMs, 0.5)), "%.4f".formatted(percentile(tickMs, 0.95)),
                            "%.4f".formatted(mean(tickMs)), "%.2f".formatted(stats[2] / 1024.0 / MEASURED_TICKS),
                            "%.4f".formatted(percentile(FRAME_MS, 0.5)), "%.4f".formatted(percentile(FRAME_MS, 0.95)),
                            "%.4f".formatted(mean(FRAME_MS)), "%.2f".formatted(percentile(FRAME_KB, 0.5)),
                            "%.1f".formatted(heapPerParticle)));
                    ctx.log(row);
                    stop(run);
                    state[0] = null;
                });
    }

    // ---- effects ----------------------------------------------------------------------------------------

    /** A seeded executor that never kills or moves its objects. */
    record BenchExecutor(Level level, RandomSource random) implements IEffectExecutor {
        @Override
        public Level getLevel() {
            return level;
        }

        @Override
        public RandomSource getRandomSource() {
            return random;
        }
    }

    private static Run start(TestContext ctx, Case c, boolean writeFixture) {
        var engine = Minecraft.getInstance().particleEngine;
        clearEngine();
        System.gc();
        long heapBefore = usedHeap();
        FX fx;
        FX sub;
        if (c.oldSave()) {
            fx = load(oldFixture(c));
            sub = load(oldFixture(null));
        } else {
            fx = new FX();
            fx.getFxData().objects().add(createEmitter(c));
            sub = new FX();
            sub.getFxData().objects().add(createSubEmitter());
            if (writeFixture) {
                save(fx, fixture(FXProject.VERSION, c));
                save(sub, fixture(FXProject.VERSION, null));
            }
        }
        cache().put(SUB_FX, sub);
        var runtime = fx.createRuntime();
        runtime.root.updatePos(center(c));
        runtime.emit(new BenchExecutor(ctx.level(), RandomSource.create(42L)));
        ParticleEmitter emitter = null;
        for (var object : runtime.objects.values()) {
            if (object instanceof ParticleEmitter particleEmitter) emitter = particleEmitter;
        }
        ctx.require("the effect holds a particle emitter", emitter != null);
        return new Run(c, runtime, emitter, heapBefore);
    }

    /** Vanilla's clear is private; setLevel clears the same way and Photon's mixin counts it as a wipe. */
    static void clearEngine() {
        var mc = Minecraft.getInstance();
        mc.particleEngine.setLevel(mc.level);
    }

    private static void stop(Run run) {
        run.runtime().destroy(true);
        clearEngine();
    }

    static Vector3f center(Case c) {
        var origin = ORIGIN.get();
        float up = c.workload() == Workload.COLLISION ? 5 : 4;
        return new Vector3f(origin.getX() + 0.5f, origin.getY() + up, origin.getZ() + 0.5f);
    }

    static ParticleEmitter createEmitter(Case c) {
        var emitter = new ParticleEmitter();
        var config = emitter.config;
        int n = c.particles();
        config.setLooping(true);
        config.setDuration(100);
        config.setStartLifetime(NumberFunction.constant(LIFETIME));
        config.setStartSpeed(new RandomConstant(0.02, 0.08));
        var size = new RandomConstant(0.1, 0.3);
        config.setStartSize(new NumberFunction3(size, size, size));
        config.setMaxParticles((int) (n * 1.25f) * (c.workload() == Workload.TRAILS ? 2 : 1));
        config.emission.setEmissionRate(NumberFunction.constant(n / (float) LIFETIME));
        var sphere = new Sphere();
        sphere.setRadius(3);
        config.shape.setShape(sphere);

        config.colorOverLifetime.setEnable(true);
        config.colorOverLifetime.setColor(new Gradient(new GradientColor(0xFFFFFFFF, 0xFFFFB040, 0x00FF3000)));
        config.sizeOverLifetime.setEnable(true);
        config.sizeOverLifetime.setSize(new NumberFunction3(sizeCurve(), sizeCurve(), sizeCurve()));

        switch (c.workload()) {
            case NOISE -> {
                config.noise.setEnable(true);
                config.noise.setFrequency(0.5f);
                config.noise.setPosition(new NumberFunction3(0.4, 0.4, 0.4));
            }
            case COLLISION -> {
                config.setSimulationSpace(ParticleConfig.Space.World);
                config.setStartSpeed(new RandomConstant(0.1, 0.3));
                config.setGravityModifier(NumberFunction.constant(V6ToV7Phase1Fix.LEGACY_GRAVITY_TO_UNITY));
                var physics = config.physics;
                physics.setEnable(true);
                physics.setHasCollision(true);
                physics.setFriction(NumberFunction.constant(0.98f));
                physics.setBounceChance(NumberFunction.constant(1));
                physics.setBounceRate(NumberFunction.constant(0.4f));
            }
            case TRAILS -> {
                config.trails.setEnable(true);
                config.trails.setLifetime(NumberFunction.constant(0.25f));
            }
            case SUB_EMITTERS -> {
                config.subEmitters.setEnable(true);
                var sub = new SubEmittersSetting.Emitter();
                sub.setFxLocation(SUB_FX);
                sub.setEvent(SubEmittersSetting.Event.Death);
                sub.setEmitProbability(NumberFunction.constant(0.25f));
                config.subEmitters.getEmitters().add(sub);
            }
            case INSTANCED_TEXTURE -> config.renderer.setUseGPUInstance(true);
            case INSTANCED_KILA -> {
                config.renderer.setUseGPUInstance(true);
                var kila = new KilaMaterial();
                kila.dissolve.setEnable(true);
                config.renderer.getMaterials().clear();
                config.renderer.getMaterials().add(new MaterialSetting(kila));
            }
            default -> {
            }
        }
        return emitter;
    }

    static ParticleEmitter createSubEmitter() {
        var emitter = new ParticleEmitter();
        var config = emitter.config;
        config.setLooping(false);
        config.setDuration(20);
        config.setStartLifetime(NumberFunction.constant(15));
        config.setStartSpeed(new RandomConstant(0.02, 0.06));
        config.setStartSize(new NumberFunction3(0.08, 0.08, 0.08));
        config.setMaxParticles(16);
        config.emission.setEmissionRate(NumberFunction.constant(0));
        var burst = new EmissionSetting.Burst();
        burst.time = 0;
        burst.cycles = 1;
        burst.setCount(NumberFunction.constant(4));
        config.emission.getBursts().add(burst);
        var sphere = new Sphere();
        sphere.setRadius(0.2f);
        config.shape.setShape(sphere);
        config.colorOverLifetime.setEnable(true);
        config.colorOverLifetime.setColor(new Gradient(new GradientColor(0xFFFFFFFF, 0x00FFFFFF)));
        return emitter;
    }

    static Curve sizeCurve() {
        return new Curve(0, 2, 0, 1, "t", "size", new ECBCurves(0, 0.3f, 0.3f, 1f, 0.7f, 1f, 1, 0.1f));
    }

    // ---- fixtures ---------------------------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    static Map<Identifier, FX> cache() {
        try {
            var field = FXHelper.class.getDeclaredField("CACHE");
            field.setAccessible(true);
            return (Map<Identifier, FX>) field.get(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    static Path fixture(int version, Case c) {
        var name = c == null ? "sub" : c.workload().id() + "_" + c.particles();
        return FIXTURES.resolve("v" + version).resolve(name + FX.SUFFIX);
    }

    /** The oldest fixture a tree older than this one wrote for the case (null case: the sub-emitter effect). */
    static Path oldFixture(Case c) {
        for (int version = 1; version < FXProject.VERSION; version++) {
            var file = fixture(version, c == null ? null : new Case(c.workload(), c.particles(), false));
            if (Files.isRegularFile(file)) return file;
        }
        return null;
    }

    static void save(FX fx, Path file) {
        try {
            var tag = fx.serializeNBT(Platform.getFrozenRegistry());
            tag.putInt("version", FXProject.VERSION);
            Files.createDirectories(file.getParent());
            NbtIo.writeCompressed(tag, file);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static FX load(Path file) {
        try {
            CompoundTag tag = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
            tag = FXHelper.applyVersionFixes(tag);
            var fx = new FX();
            fx.deserializeNBT(Platform.getFrozenRegistry(), tag);
            return fx;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---- stats ------------------------------------------------------------------------------------------

    static long usedHeap() {
        var runtime = Runtime.getRuntime();
        return runtime.totalMemory() - runtime.freeMemory();
    }

    static Recording startJfr() {
        if (System.getenv("PHOTON_BENCH_JFR") == null) return null;
        var recording = new Recording();
        recording.enable("jdk.ExecutionSample").withPeriod(Duration.ofMillis(1));
        recording.enable("jdk.ObjectAllocationSample").with("throttle", "2000/s");
        recording.start();
        return recording;
    }

    static void stopJfr(Recording recording, String label) {
        if (recording == null) return;
        recording.stop();
        try {
            var dir = Path.of(System.getenv("PHOTON_BENCH_JFR"));
            Files.createDirectories(dir);
            recording.dump(dir.resolve(label.replace(':', '-') + ".jfr"));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } finally {
            recording.close();
        }
    }

    static double percentile(DoubleArrayList samples, double p) {
        if (samples.isEmpty()) return Double.NaN;
        double[] sorted = samples.toDoubleArray();
        java.util.Arrays.sort(sorted);
        return sorted[Math.min(sorted.length - 1, (int) Math.floor(p * (sorted.length - 1) + 0.5))];
    }

    static double mean(DoubleArrayList samples) {
        double sum = 0;
        for (int i = 0; i < samples.size(); i++) sum += samples.getDouble(i);
        return samples.isEmpty() ? Double.NaN : sum / samples.size();
    }

    private static void writeTable(TestContext ctx) {
        var runtime = Runtime.getRuntime();
        var text = new StringBuilder()
                .append("# Particle perf bench (format v").append(FXProject.VERSION).append(")\n\n")
                .append("CPU threads: ").append(runtime.availableProcessors())
                .append(", JVM: ").append(System.getProperty("java.vm.name")).append(' ')
                .append(System.getProperty("java.version")).append(", window ")
                .append(Minecraft.getInstance().getWindow().getWidth()).append('x')
                .append(Minecraft.getInstance().getWindow().getHeight()).append("  \n")
                .append("Lifetime ").append(LIFETIME).append(" ticks, ").append(SETTLE_TICKS).append(" ticks to settle, ")
                .append(MEASURED_TICKS).append(" ticks and ").append(MEASURED_FRAMES)
                .append(" frames measured. Tick = one vanilla particle engine tick (the effect, plus its sub-emitter ")
                .append("effects), client thread. Render = AFTER_TRIPWIRE_BLOCKS to AFTER_PARTICLES. Heap = used heap ")
                .append("after a full GC, per live particle.\n\n")
                .append("| case | alive | fx objects | tick median ms | tick p95 ms | tick KB | render median ms ")
                .append("| render p95 ms | render KB/frame | heap B/particle |\n")
                .append("|---|---|---|---|---|---|---|---|---|---|\n");
        ROWS.forEach(row -> text.append(row).append('\n'));
        var file = ctx.outDir().resolve("particle-perf-bench.md");
        var tsv = ctx.outDir().resolve("particle-perf-bench.tsv");
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, text.toString());
            Files.writeString(tsv, String.join("\n", TSV) + "\n");
            ctx.log("wrote " + file.toAbsolutePath());
        } catch (IOException e) {
            ctx.check("bench table written", false, file.toString(), e.getMessage());
        }
    }
}
