package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.emitter.data.EmissionSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.nio.file.Files;
import java.time.Duration;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import jdk.jfr.Recording;
import net.minecraft.core.BlockPos;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11C;

/** What a frame costs with many particles, on the CPU and on the GPU. Only measures; nothing here can fail by being slow. */
@LDLRegisterClient(name = "vfx_bench", group = "photon_bench", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxBenchScenario implements UIScenario {
    /** {@code -Dphoton.vfx.bench=particles,collide,smoke,emitters,missile_swarm} for some of it alone; the names of presets have those measured. */
    private static final String WANTED = "photon.vfx.bench";
    /** Has each case leave a flight recording beside the report. Wants {@code -XX:+DebugNonSafepoints}. */
    private static final boolean RECORDED = Boolean.getBoolean("photon.vfx.bench.jfr");
    private static final int FRAMES = RECORDED ? 800 : 150;
    /** Of a case at most, for a GPU that takes seconds for a frame. */
    private static final double LONGEST = 8;
    private static final ThreadMXBean THREADS = ManagementFactory.getThreadMXBean();
    private static long began, worked;
    private static int frames;
    private static final Consumer<RenderFrameEvent.Post> COUNTER = event -> frames++;

    @Override
    public void configure(ScenarioOptions options) {
        options.scenarioTimeoutMs(600_000).defaultTimeoutMs(60_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        var wanted = List.of(System.getProperty(WANTED, "particles,smoke").split(","));
        s.step("no shader pack, no limit", ctx -> {
            LightTestConfig.selectShaderPack(null);
            LightTestConfig.set(ctx.mc().options.framerateLimit(), 260);
            LightTestConfig.set(ctx.mc().options.enableVsync(), false);
            ctx.requirePlayer().setXRot(0);
            NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Post.class, COUNTER);
            for (int count : new int[] {10_000, 100_000, 1_000_000}) {
                for (var sort : new String[] {OutputContext.SORT_OFF, OutputContext.SORT_FAR_FIRST}) {
                    VfxTest.graph("bench" + count + sort, graph -> {
                        var system = new VfxGraphs(graph).capacity(count).burst(count).start(SetAttributeBlock.Lifetime.class, 1000f)
                                .start(SetAttributeBlock.Size.class, 0.02f)
                                .startBetween(SetAttributeBlock.Position.class, new Vector3f(-4), new Vector3f(4));
                        VFXGraph.setInput(system.each(GravityBlock.class), "force", new Vector3f(0, -0.01f, 0));
                        system.each(TurbulenceBlock.class);
                        VFXGraph.setOption(system.output, OutputContext.SORT, sort);
                    });
                }
            }
        });
        measure(s, "nothing", null);
        if (wanted.contains("particles")) particles(s);
        if (wanted.contains("collide")) collide(s);
        if (wanted.contains("smoke")) smoke(s);
        if (wanted.contains("emitters")) emitters(s);
        for (var name : VFXPresets.all().keySet()) {
            if (wanted.contains(name)) measure(s, name, () -> VfxTest.emitter(VFXPresets.path(name)));
        }
        s.teardown("clean up", ctx -> {
            NeoForge.EVENT_BUS.unregister(COUNTER);
            VfxTest.clean();
            LightTestConfig.restore();
        });
    }

    private static void particles(ScenarioBuilder s) {
        for (int count : new int[] {10_000, 50_000}) measure(s, "CPU " + count, () -> onCpu(count));
        for (int count : new int[] {10_000, 100_000, 1_000_000}) {
            for (var sort : new String[] {OutputContext.SORT_OFF, OutputContext.SORT_FAR_FIRST}) {
                measure(s, "GPU " + count + (sort.equals(OutputContext.SORT_OFF) ? "" : " sorted"),
                        () -> VfxTest.emitter(VfxTest.path("bench" + count + sort)));
            }
        }
    }

    /** The same particles, which fall through the ground or bounce on it for ever. */
    private static void collide(ScenarioBuilder s) {
        for (int count : new int[] {10_000, 100_000, 1_000_000}) {
            for (boolean collides : new boolean[] {false, true}) {
                measure(s, "GPU " + count + (collides ? " that bounce on blocks" : " that pass blocks"), () -> VfxTest.emitter(VfxTest.graph("bench_blocks" + count + collides, graph -> {
                    var system = graph.system().capacity(count).world();
                    system.spawn(SpawnBurstBlock.class).input("count", (float) count);
                    system.start(SetAttributeBlock.Lifetime.class).input("value", 1000f);
                    system.start(SetAttributeBlock.Size.class).input("value", 0.02f);
                    system.start(SetAttributeBlock.Position.class).between(new Vector3f(-4, 0, -4), new Vector3f(4, 8, 4));
                    system.update(GravityBlock.class).input("force", new Vector3f(0, collides ? -9.8f : -0.01f, 0));
                    system.update(TurbulenceBlock.class);
                    if (collides) system.update(CollideBlocksBlock.class).input("bounce", 0.95f).input("friction", 0f);
                    system.output(QuadOutputContext.class);
                })));
            }
        }
    }

    /** What is left when there are hardly any particles. */
    private static void emitters(ScenarioBuilder s) {
        Consumer<VFXGraph> small = graph -> {
            var system = graph.system().capacity(64);
            system.spawn(SpawnRateBlock.class).input("rate", 30f);
            system.start(SetAttributeBlock.Lifetime.class).input("value", 1f);
            system.start(SetAttributeBlock.Size.class).input("value", 0.05f);
            system.update(GravityBlock.class);
            system.output(QuadOutputContext.class);
        };
        for (int count : new int[]{16, 64}) {
            measure(s, "one effect of " + count + " emitters", () -> VfxTest.emitter(VfxTest.graph("bench_many" + count, graph -> {
                for (int i = 0; i < count; i++) small.accept(graph);
            })));
            measure(s, count + " effects of one emitter", count, () -> VfxTest.emitter(VfxTest.graph("bench_one", small)));
        }
    }

    private static void smoke(ScenarioBuilder s) {
        for (int cells : new int[]{48, 64, 96, 128}) {
            s.step("the gas of " + cells, ctx -> gas(ctx, cells)).frames(5);
            measure(s, "smoke of " + cells, () -> VfxTest.emitter(VfxTest.graph("bench_smoke" + cells, graph -> smoke(graph, cells))));
        }
    }

    private static void smoke(VFXGraph graph, int cells) {
        var system = VfxSmokeScenario.calm(graph);
        VfxSmokeScenario.set(system, SmokeOutputContext.BOX_SIZE, new Vector3f(6));
        VfxSmokeScenario.set(system, SmokeOutputContext.RESOLUTION, cells);
        VfxSmokeScenario.set(system, SmokeOutputContext.DISSIPATION, 0.5f);
        VfxSmokeScenario.set(system, SmokeOutputContext.BUOYANCY, 4f);
        VfxSmokeScenario.set(system, SmokeOutputContext.TURBULENCE, 1f);
        VfxSmokeScenario.set(system, SmokeOutputContext.VORTICITY, 0.5f);
        VFXGraph.setInput(system.output, "radius", 1.5f);
    }

    private static void gas(TestContext ctx, int cells) {
        try (var sim = new VfxSim(graph -> smoke(graph, cells)).step(0.02)) {
            sim.run(0.5);
            GL11C.glFinish();
            long start = System.nanoTime();
            for (int i = 0; i < 40; i++) sim.run(0.02);
            GL11C.glFinish();
            var result = "gas of %d^3 cells: %.2f ms a step".formatted(cells, (System.nanoTime() - start) / 40e6);
            ctx.log(result);
            Photon.LOGGER.info(result);
        }
    }

    private static void measure(ScenarioBuilder s, String what, Supplier<IFXObject> effect) {
        measure(s, what, 1, effect);
    }

    private static void measure(ScenarioBuilder s, String what, int times, Supplier<IFXObject> effect) {
        s.step(what, ctx -> {
                    start();
                    if (effect == null) return;
                    var player = ctx.requirePlayer();
                    var at = BlockPos.containing(player.getEyePosition().add(player.getLookAngle().scale(8)));
                    for (int i = 0; i < times; i++) VfxTest.play(ctx, at.offset(i % 8 - 4, i / 8 - 4, 0), effect.get());
                })
                .waitUntil("it is up", ctx -> frames >= 60 || seconds() > LONGEST / 2)
                .ticks(20)
                .step("begin " + what, ctx -> {
                    if (RECORDED) ctx.put("recording", record());
                    start();
                })
                .waitUntil("enough frames", ctx -> frames >= FRAMES || seconds() > LONGEST)
                .step("end " + what, ctx -> {
                    var result = "%s: %.2f ms a frame, %.2f of it on the CPU".formatted(what, seconds() * 1e3 / Math.max(1, frames), (THREADS.getCurrentThreadCpuTime() - worked) / 1e6 / Math.max(1, frames));
                    ctx.log(result);
                    Photon.LOGGER.info(result);
                    if (RECORDED) keep(ctx, what);
                    VfxTest.stop();
                })
                .frames(3);
    }

    private static Recording record() {
        var recording = new Recording();
        recording.enable("jdk.ExecutionSample").withPeriod(Duration.ofMillis(1));
        recording.enable("jdk.NativeMethodSample").withPeriod(Duration.ofMillis(1));
        recording.start();
        return recording;
    }

    private static void keep(TestContext ctx, String what) {
        try (var recording = ctx.<Recording>get("recording")) {
            recording.stop();
            Files.createDirectories(ctx.outDir());
            recording.dump(ctx.outDir().resolve(what.replace(' ', '_') + ".jfr"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void start() {
        began = System.nanoTime();
        worked = THREADS.getCurrentThreadCpuTime();
        frames = 0;
    }

    private static double seconds() {
        return (System.nanoTime() - began) / 1e9;
    }

    private static IFXObject onCpu(int count) {
        var emitter = new ParticleEmitter();
        var config = emitter.config;
        config.setLooping(true);
        config.setDuration(100000);
        config.setStartLifetime(NumberFunction.constant(20000));
        config.setStartSpeed(NumberFunction.constant(0));
        config.setStartSize(new NumberFunction3(0.01, 0.01, 0.01));
        config.setMaxParticles(count);
        config.shape.setScale(new NumberFunction3(8, 8, 8));
        config.emission.setEmissionRate(NumberFunction.constant(0));
        config.noise.setEnable(true);
        var burst = new EmissionSetting.Burst();
        burst.time = 0;
        burst.setCount(NumberFunction.constant(count));
        burst.cycles = 1;
        config.emission.getBursts().add(burst);
        return emitter;
    }
}
