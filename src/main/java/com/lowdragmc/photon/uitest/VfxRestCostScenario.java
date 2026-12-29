package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import com.lowdragmc.photon.client.vfx.runtime.VFXScheduler;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.opengl.GL33C;

/** What leaving out emitters that have nothing to do saves: a frame with several of a graph, on both processors. */
@LDLRegisterClient(name = "vfx_rest_cost", group = "photon_tools", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxRestCostScenario implements UIScenario {
    private static final int AT_ONCE = 8;
    private static boolean listening, counting;
    private static long began;
    private static int query;
    private static final List<Double> CPU = new ArrayList<>();
    private static final List<Integer> GPU = new ArrayList<>();

    @Override
    public void configure(ScenarioOptions options) {
        options.requiresWorld(true).scenarioTimeoutMs(500_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("listen", VfxRestCostScenario::listen).ticks(5);
        measure(s, "nothing", 0, true);
        for (var name : System.getProperty("photon.vfx.presets", "great_sword,water_slash,holy_swords,explosion").split(",")) {
            for (boolean rests : new boolean[]{true, false}) measure(s, name, AT_ONCE, rests);
        }
        s.teardown("as before", ctx -> {
            VFXScheduler.rests = true;
            VfxTest.clean();
            LightTestConfig.restore();
        });
    }

    private static void listen(TestContext ctx) {
        LightTestConfig.selectShaderPack(null);
        LightTestConfig.set(ctx.mc().options.framerateLimit(), 260);
        LightTestConfig.set(ctx.mc().options.enableVsync(), false);
        if (listening) return;
        listening = true;
        NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Pre.class, event -> {
            if (!counting) return;
            query = GL33C.glGenQueries();
            GL33C.glBeginQuery(GL33C.GL_TIME_ELAPSED, query);
            began = System.nanoTime();
        });
        NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Post.class, event -> {
            if (query == 0) return;
            CPU.add((System.nanoTime() - began) / 1e6);
            GL33C.glEndQuery(GL33C.GL_TIME_ELAPSED);
            GPU.add(query);
            query = 0;
        });
    }

    private static void measure(ScenarioBuilder s, String name, int count, boolean rests) {
        s.timeoutMs(60_000).step(name, ctx -> {
            VFXScheduler.rests = rests;
            var player = ctx.requirePlayer();
            var look = player.getLookAngle();
            for (int i = 0; i < count; i++) {
                var at = player.position().add(new Vec3(look.x, 0, look.z).normalize().scale(12 + 4 * i));
                VfxTest.play(ctx, BlockPos.containing(at), VfxTest.emitter(VFXPresets.path(name)));
            }
            counting = true;
        }).timeoutMs(60_000).ticks(160).step("so much", ctx -> {
            counting = false;
            double gpu = GPU.stream().mapToDouble(each -> GL33C.glGetQueryObjectui64(each, GL33C.GL_QUERY_RESULT) / 1e6).average().orElse(0);
            GPU.forEach(GL33C::glDeleteQueries);
            ctx.log("%d %s %s: %.2f ms of the CPU, %.2f ms of the GPU, %d frames".formatted(count, name, rests ? "that rest" : "all the time",
                    CPU.stream().mapToDouble(each -> each).average().orElse(0), gpu, CPU.size()));
            GPU.clear();
            CPU.clear();
            VfxTest.stop();
        }).ticks(5);
    }
}
