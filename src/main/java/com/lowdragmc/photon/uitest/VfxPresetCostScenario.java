package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import java.util.Arrays;
import java.util.List;
import org.joml.Vector3d;

import static org.lwjgl.opengl.GL33C.*;

/** What a step of each preset takes on the GPU, drawing aside. Only measures: {@code -Dphoton.vfx.presets=pond,sparks} for some of them. */
@LDLRegisterClient(name = "vfx_bench_presets", group = "photon_bench", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxPresetCostScenario implements UIScenario {
    private static final double STEP = 1 / 60.0;
    private static final int STEPS = 300, ROUNDS = 3;

    @Override
    public void configure(ScenarioOptions options) {
        options.scenarioTimeoutMs(280_000).defaultTimeoutMs(60_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        var wanted = List.of(System.getProperty("photon.vfx.presets", "").split(","));
        for (var name : VFXPresets.all().keySet()) {
            if (wanted.contains("") || wanted.contains(name)) s.step(name, ctx -> measure(ctx, name)).frames(2);
        }
    }

    private static void measure(TestContext ctx, String name) {
        var place = ctx.requirePlayer().position().add(0, 2, 6);
        var graph = VFXPresets.all().get(name).get();
        int query = glGenQueries();
        try (var sim = new VfxSim(graph).step(STEP).in(ctx.level(), new Vector3d(place.x, place.y, place.z))) {
            var each = new double[ROUNDS];
            for (int round = 0; round < ROUNDS; round++) {
                sim.again();
                glFinish();
                glBeginQuery(GL_TIME_ELAPSED, query);
                sim.run(STEPS * STEP);
                glEndQuery(GL_TIME_ELAPSED);
                each[round] = glGetQueryObjectui64(query, GL_QUERY_RESULT) / 1e6 / STEPS;
            }
            Arrays.sort(each);
            ctx.log("%-16s %.3f ms a step".formatted(name, each[ROUNDS / 2]));
        } finally {
            glDeleteQueries(query);
        }
    }
}
