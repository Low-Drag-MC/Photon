package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.compat.iris.IrisCompat;
import com.lowdragmc.photon.client.compat.iris.PackScene;
import com.lowdragmc.photon.client.light.LightPassTimer;
import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.Set;
import java.util.function.Consumer;

/**
 * What effects cost under a shader pack: CPU time of the level and of the whole frame without any, with them over the
 * finished frame and inside of the pack's picture, and the longest frames on the way there. Run it alone.
 */
@LDLRegisterClient(name = "iris_fx_bench", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class IrisFxBenchScenario implements UIScenario {
    private static final int FRAMES = 600;

    private static final DoubleArrayList LEVEL_MS = new DoubleArrayList();
    private static long levelBegan;
    private static final Consumer<RenderLevelStageEvent> LEVEL_START = event -> {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) levelBegan = System.nanoTime();
    };
    private static final Consumer<RenderLevelStageEvent> LEVEL_END = event -> {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) LEVEL_MS.add((System.nanoTime() - levelBegan) / 1e6);
    };

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "render", "bench").scenarioTimeoutMs(900_000).defaultTimeoutMs(60_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("uncap the frame rate, hide the gui", ctx -> {
                    var options = ctx.mc().options;
                    LightTestConfig.set(options.framerateLimit(), 260);
                    LightTestConfig.set(options.enableVsync(), false);
                    ctx.mc().options.hideGui = true;
                    NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, RenderLevelStageEvent.class, LEVEL_START);
                    NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, RenderLevelStageEvent.class, LEVEL_END);
                })
                .server("a floor by day", sc -> {
                    var at = LightSite.claim(sc.player());
                    var level = sc.level();
                    level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false, level.getServer());
                    level.setDayTime(6000);
                    level.setWeatherParameters(1_000_000, 0, false, false);
                    for (var pos : BlockPos.betweenClosed(at.offset(-14, 0, -2), at.offset(14, 10, 14))) {
                        level.setBlockAndUpdate(pos, (pos.getY() == at.getY() ? Blocks.SMOOTH_STONE : Blocks.AIR).defaultBlockState());
                    }
                    sc.player().teleportTo(level, at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5, Set.of(), 0, 0);
                    IrisFxInPackScenario.at(at);
                })
                .serverTicks(20);
        IrisPackSceneScenario.packs(s).forEach(pack -> define(s, pack));
        s.teardown("stop everything", ctx -> {
            IrisFxInPackScenario.stop();
            IrisFxInPackScenario.dark();
            LightPassTimer.recording = false;
            NeoForge.EVENT_BUS.unregister(LEVEL_START);
            NeoForge.EVENT_BUS.unregister(LEVEL_END);
            ctx.mc().options.hideGui = false;
            LightTestConfig.restore();
        }).teardownServer("go home", sc -> LightSite.release(sc.player()));
    }

    private static void define(ScenarioBuilder s, String pack) {
        s.step("load " + pack, ctx -> {
            IrisFxInPackScenario.stop();
            IrisFxInPackScenario.inPack(false);
            LightTestConfig.selectShaderPack(pack);
        }).waitUntil("the pack " + pack, ctx -> IrisCompat.isUsingShaderPack());
        measure(s, pack, "the pack by itself", 12_000);
        s.step("effects over it (" + pack + ")", ctx -> IrisFxInPackScenario.scene());
        watch(s, pack, "effects going over it");
        measure(s, pack, "effects over it", 1_000);
        s.step("effects inside (" + pack + ")", ctx -> IrisFxInPackScenario.inPack(true));
        watch(s, pack, "effects going inside");
        s.check("they are (" + pack + ")", ctx -> PackScene.planned() != null);
        measure(s, pack, "effects inside", 1_000);
        s.step("a light (" + pack + ")", ctx -> {
            IrisFxInPackScenario.inPack(false);
            IrisFxInPackScenario.light();
        });
        measure(s, pack, "lit, effects over it", 1_000);
        s.step("effects inside, lit (" + pack + ")", ctx -> IrisFxInPackScenario.inPack(true));
        measure(s, pack, "lit, effects inside", 1_000);
        s.step("one that reads the picture (" + pack + ")", ctx -> IrisFxInPackScenario.pane(true));
        measure(s, pack, "lit, one inside that reads the picture", 1_000);
        s.step("dark (" + pack + ")", ctx -> IrisFxInPackScenario.dark());
    }

    /** The longest frames of the next four seconds. */
    private static void watch(ScenarioBuilder s, String pack, String what) {
        var frames = new DoubleArrayList();
        frames(s, what + " (" + pack + ")", frames, 4_000, 0, ctx -> {
            var sorted = new DoubleArrayList(frames);
            sorted.unstableSort((a, b) -> Double.compare(b, a));
            ctx.log("%s | %s | longest frames %.1f, %.1f, %.1f ms, together over 20 ms: %.0f ms".formatted(pack, what, sorted.getDouble(0),
                    sorted.getDouble(1), sorted.getDouble(2), frames.doubleStream().filter(ms -> ms > 20).sum()));
        });
    }

    private static void measure(ScenarioBuilder s, String pack, String what, long settleMillis) {
        var none = new DoubleArrayList();
        frames(s, "settle, " + what + " (" + pack + ")", none, settleMillis, 0, ctx -> {
            LEVEL_MS.clear();
            LightPassTimer.clearSamples();
            LightPassTimer.recording = true;
        });
        var frames = new DoubleArrayList();
        frames(s, what + " (" + pack + ")", frames, 0, FRAMES, ctx -> {
            LightPassTimer.recording = false;
            var light = LightPassTimer.TOTAL_MS.isEmpty() ? "" : ", light %s ms on the GPU and %s ms to submit".formatted(
                    stat(LightPassTimer.TOTAL_MS), stat(LightPassTimer.CPU_MS));
            ctx.log("%s | %s | level %s ms, frame %s ms%s".formatted(pack, what, stat(LEVEL_MS), stat(frames), light));
        });
    }

    /** Median and 95th percentile. */
    private static String stat(DoubleArrayList samples) {
        return "%.2f / %.2f".formatted(DynamicLightBenchScenario.percentile(samples, 0.5), DynamicLightBenchScenario.percentile(samples, 0.95));
    }

    private static void frames(ScenarioBuilder s, String what, DoubleArrayList frameMs, long millis, int count, Consumer<TestContext> then) {
        long[] began = {0}, last = {0};
        s.step(what, ctx -> {
            long now = System.nanoTime();
            if (began[0] == 0) began[0] = now;
            else frameMs.add((now - last[0]) / 1e6);
            last[0] = now;
            if (frameMs.size() < count || now - began[0] < millis * 1_000_000) {
                ctx.repeat(what);
                return;
            }
            then.accept(ctx);
        });
    }
}
