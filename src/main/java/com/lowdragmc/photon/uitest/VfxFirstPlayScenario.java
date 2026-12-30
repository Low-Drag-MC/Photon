package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import com.lowdragmc.photon.client.vfx.runtime.VFXProgram;
import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Locale;
import jdk.jfr.Recording;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

/** How long the game stands still when a graph is played for the first time, and the second time. {@code -Dphoton.vfx.jfr=dir} for what it is busy with. */
@LDLRegisterClient(name = "vfx_first_play", group = "photon_tools", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxFirstPlayScenario implements UIScenario {
    private static final DoubleArrayList FRAMES = new DoubleArrayList();
    private static boolean listening, counting;
    private static long last;
    @Nullable
    private static Recording recording;

    @Override
    public void configure(ScenarioOptions options) {
        options.requiresWorld(true).scenarioTimeoutMs(280_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("nobody waits", ctx -> {
            VFXProgram.setWaiting(false);
            LightTestConfig.selectShaderPack(null);
            if (listening) return;
            listening = true;
            NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Pre.class, event -> {
                long now = System.nanoTime();
                if (counting) FRAMES.add((now - last) / 1e6);
                last = now;
            });
        }).ticks(40);
        for (var name : System.getProperty("photon.vfx.presets", "water_storm,water_slash,breaking_shield,dark_whirlwind,great_sword").split(",")) {
            play(s, name, "first");
            play(s, name, "again");
        }
        s.teardown("as before", ctx -> {
            counting = false;
            VFXProgram.setWaiting(true);
            VfxTest.clean();
            LightTestConfig.restore();
        });
    }

    private static void play(ScenarioBuilder s, String name, String time) {
        s.timeoutMs(60_000).step(name + " " + time, ctx -> {
            if (System.getProperty("photon.vfx.jfr") != null && time.equals("first")) {
                recording = new Recording();
                recording.enable("jdk.ExecutionSample").withPeriod(Duration.ofMillis(1));
                recording.enable("jdk.NativeMethodSample").withPeriod(Duration.ofMillis(1));
                recording.start();
            }
            var look = ctx.requirePlayer().getLookAngle();
            var at = ctx.requirePlayer().position().add(new Vec3(look.x, 0, look.z).normalize().scale(12));
            FRAMES.clear();
            counting = true;
            VfxTest.play(ctx, BlockPos.containing(at), VfxTest.emitter(VFXPresets.path(name)));
        }).timeoutMs(60_000).ticks(200).step("so long", ctx -> {
            counting = false;
            log(ctx, name + " " + time);
            VfxTest.stop();
            if (recording != null) save(recording, name);
            recording = null;
        }).ticks(20);
    }

    private static void log(TestContext ctx, String what) {
        var text = new StringBuilder();
        double at = 0, usual = FRAMES.doubleStream().sorted().skip(FRAMES.size() / 2).findFirst().orElse(0);
        for (double each : FRAMES) {
            if (each > Math.max(25, 2 * usual)) text.append(String.format(Locale.ROOT, " %.0f at %.2f s,", each, at / 1000));
            at += each;
        }
        ctx.log(String.format(Locale.ROOT, "%-24s usual %.1f ms, longest %.0f:%s", what, usual, FRAMES.doubleStream().max().orElse(0), text));
    }

    private static void save(Recording recording, String name) {
        try (recording) {
            recording.stop();
            var file = Path.of(System.getProperty("photon.vfx.jfr"), name + ".jfr");
            Files.createDirectories(file.getParent());
            recording.dump(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
