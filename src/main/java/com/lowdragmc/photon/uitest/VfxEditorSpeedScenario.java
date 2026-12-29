package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.runtime.VFXProgram;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import jdk.jfr.Recording;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

/** How long the editor takes for its frames with a graph open, with -Dphoton.vfx.jfr=dir also where the time goes. */
@LDLRegisterClient(name = "vfx_editor_speed", group = "photon_tools", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxEditorSpeedScenario implements UIScenario {
    private static final List<Double> FRAMES = new ArrayList<>();
    private static boolean listening;
    private static long began;

    @Override
    public void configure(ScenarioOptions options) {
        options.requiresWorld(true).scenarioTimeoutMs(500_000).defaultTimeoutMs(60_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("listen", ctx -> {
            if (!listening) NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Pre.class, event -> {
                long now = System.nanoTime();
                FRAMES.add((now - began) / 1e6);
                began = now;
            });
            listening = true;
            VFXProgram.setWaiting(false);
            LightTestConfig.set(ctx.mc().options.framerateLimit(), 260);
            LightTestConfig.set(ctx.mc().options.enableVsync(), false);
        });
        for (var name : System.getProperty("photon.vfx.presets", "fountain,great_sword,water_slash").split(",")) {
            s.step("record", ctx -> record(ctx, name + "_open"));
            VfxEditing.open(s, name);
            s.frames(60).step("that was opening", ctx -> report(ctx, name + ", opening"));
            s.step("record", ctx -> record(ctx, name + "_idle")).frames(80).step("that was looking", ctx -> report(ctx, name + ", as it is"));
            s.step("record", ctx -> record(ctx, name + "_module")).step("open a module", ctx -> {
                var view = VfxEditing.view(ctx);
                view.open(VFXOutline.of((VFXGraph) view.getGraph()).emitters().getFirst().initialize().getBlocks().iterator().next());
            }).frames(60).step("that was a module", ctx -> report(ctx, name + ", a module"));
            s.step("close it", ctx -> ctx.mc().setScreen(null)).frames(10);
        }
        s.teardown("as before", ctx -> {
            VFXProgram.setWaiting(true);
            LightTestConfig.restore();
        });
    }

    private static void record(TestContext ctx, String name) {
        FRAMES.clear();
        if (System.getProperty("photon.vfx.jfr") == null) return;
        var recording = ctx.put("recording", new Recording());
        recording.enable("jdk.ExecutionSample").withPeriod(Duration.ofMillis(5));
        recording.enable("jdk.NativeMethodSample").withPeriod(Duration.ofMillis(5));
        ctx.put("name", name);
        recording.start();
    }

    private static void report(TestContext ctx, String name) {
        var frames = List.copyOf(FRAMES);
        ctx.log("%s: %.0f ms in all, the longest %.0f, then %.1f a frame".formatted(name, frames.stream().mapToDouble(each -> each).sum(),
                frames.stream().mapToDouble(each -> each).max().orElse(0), frames.stream().skip(frames.size() / 2).sorted().skip(frames.size() / 4).findFirst().orElse(0d)));
        ctx.log(name + ": " + frames.stream().map(each -> "%.0f".formatted(each)).toList());
        if (System.getProperty("photon.vfx.jfr") == null) return;
        try (var recording = ctx.<Recording>get("recording")) {
            var file = Path.of(System.getProperty("photon.vfx.jfr"), ctx.<String>get("name") + ".jfr");
            Files.createDirectories(file.getParent());
            recording.stop();
            recording.dump(file);
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
