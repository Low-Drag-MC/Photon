package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.emitter.data.EmissionSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11C;

/** What a frame costs with many particles, on the CPU and on the GPU. Only measures; nothing here can fail by being slow. */
@LDLRegisterClient(name = "vfx_bench", group = "photon_bench", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxBenchScenario implements UIScenario {
    private static final int FRAMES = 150;
    private static long began;
    private static int frames;
    private static final Consumer<RenderFrameEvent.Post> COUNTER = event -> frames++;

    @Override
    public void configure(ScenarioOptions options) {
        options.scenarioTimeoutMs(600_000).defaultTimeoutMs(60_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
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
        for (int count : new int[] {10_000, 50_000}) measure(s, "CPU " + count, () -> onCpu(count));
        for (int count : new int[] {10_000, 100_000, 1_000_000}) {
            for (var sort : new String[] {OutputContext.SORT_OFF, OutputContext.SORT_FAR_FIRST}) {
                measure(s, "GPU " + count + (sort.equals(OutputContext.SORT_OFF) ? "" : " sorted"),
                        () -> VfxTest.emitter(VfxTest.path("bench" + count + sort)));
            }
        }
        for (int cells : new int[]{48, 64, 96, 128}) {
            s.step("the gas of " + cells, ctx -> gas(ctx, cells)).frames(5);
            measure(s, "smoke of " + cells, () -> VfxTest.emitter(VfxTest.graph("bench_smoke" + cells, graph -> smoke(graph, cells))));
        }
        s.teardown("clean up", ctx -> {
            NeoForge.EVENT_BUS.unregister(COUNTER);
            VfxTest.clean();
            LightTestConfig.restore();
        });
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
            ctx.log("gas of %d^3 cells: %.2f ms a step".formatted(cells, (System.nanoTime() - start) / 40e6));
        }
    }

    private static void measure(ScenarioBuilder s, String what, Supplier<IFXObject> effect) {
        s.step(what, ctx -> {
                    if (effect == null) return;
                    var player = ctx.requirePlayer();
                    VfxTest.play(ctx, BlockPos.containing(player.getEyePosition().add(player.getLookAngle().scale(8))), effect.get());
                })
                .frames(60)
                .ticks(20)
                .step("begin " + what, ctx -> {
                    began = System.nanoTime();
                    frames = 0;
                })
                .frames(FRAMES)
                .step("end " + what, ctx -> {
                    ctx.log("%s: %.2f ms a frame".formatted(what, (System.nanoTime() - began) / 1e6 / Math.max(1, frames)));
                    VfxTest.stop();
                })
                .frames(10);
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
