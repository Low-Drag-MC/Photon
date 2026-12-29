package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.compiler.VFXCompiler;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.LiquidOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.liquid.LiquidLook;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import com.lowdragmc.photon.client.vfx.runtime.VFXPose;
import com.lowdragmc.photon.client.vfx.runtime.VFXScheduler;
import com.lowdragmc.photon.client.vfx.smoke.SmokeGrid;
import java.util.Set;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;

import static com.lowdragmc.photon.uitest.VfxEditing.equal;
import static com.lowdragmc.photon.uitest.VfxSimulationScenario.near;

/** What smoke and liquids look like and how the gas moves, by variables that each effect has its own values of. */
@LDLRegisterClient(name = "vfx_shared_inputs", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxSharedInputsScenario implements UIScenario {

    @Override
    public void define(ScenarioBuilder s) {
        s.step("gas by variables", VfxSharedInputsScenario::gas)
                .step("the wind takes it along", VfxSharedInputsScenario::blows)
                .step("effects of one graph differ", VfxSharedInputsScenario::apart)
                .step("values of other kinds", VfxSharedInputsScenario::kinds)
                .step("liquids by variables", VfxSharedInputsScenario::liquids)
                .step("beside the code, too", VfxSharedInputsScenario::tuned)
                .step("nothing computed", VfxSharedInputsScenario::computed)
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0));
    }

    private static VFXGraph smoke() {
        var graph = new VFXGraph(false);
        var output = VfxSmokeScenario.calm(graph).output;
        graph.expose("wind", RenderTypeGraphTypes.VEC3, new Vector3f(1, 0, 0), output, SmokeOutputContext.WIND);
        graph.expose("fire", TypeHandles.HDR_COLOR, new HDRColor(1, 0.5f, 0, 1, 2), output, SmokeOutputContext.HOT);
        graph.expose("thickness", TypeHandles.FLOAT, 7f, output, SmokeOutputContext.THICKNESS);
        return graph;
    }

    private static SmokeGrid grid(VFXInstance instance) {
        return instance.systems().getFirst().smokes().getFirst();
    }

    private static void gas(TestContext ctx) {
        try (var sim = new VfxSim(smoke())) {
            var grid = grid(sim.run(0.1).instance);
            equal(ctx, "as the graph has it", new Vector3f(1, 0, 0), grid.settings().gas().wind());
            near(ctx, "a number", 7, grid.settings().look().thickness(), 0);
            near(ctx, "a colour with its intensity", 2, grid.settings().look().hot().x, 1e-3);
            near(ctx, "what was not wired", 0, grid.settings().gas().drag(), 0);
            sim.instance.set("wind", new Vector3f(0, 0, -3));
            sim.instance.set("thickness", 2f);
            sim.instance.set("fire", new HDRColor(0, 1, 0, 1, 5));
            sim.run(0.1);
            equal(ctx, "another wind while it plays", new Vector3f(0, 0, -3), grid.settings().gas().wind());
            near(ctx, "thinner", 2, grid.settings().look().thickness(), 0);
            near(ctx, "green", 5, grid.settings().look().hot().y, 1e-3);
            ctx.check("the same gas", grid == grid(sim.instance));
            sim.instance.set("wind", null);
            equal(ctx, "back to that of the graph", new Vector3f(1, 0, 0), grid.settings().gas().wind());
        }
    }

    private static void blows(TestContext ctx) {
        try (var still = new VfxSim(smoke()); var windy = new VfxSim(smoke())) {
            still.instance.set("wind", new Vector3f());
            windy.instance.set("wind", new Vector3f(6, 0, 0));
            double rests = middle(still), goes = middle(windy);
            near(ctx, "without wind it stays", 0, rests, 0.05);
            ctx.check("with it it goes", goes > 0.2, "> 0.2", goes);
        }
    }

    /** Where most of the smoke is along x, from the middle of its box in blocks. */
    private static double middle(VfxSim sim) {
        var smoke = new VfxSmokeScenario.Cells(grid(sim.run(0.6).instance).smoke());
        return (smoke.center(3).x - smoke.width / 2.0) * 4 / smoke.width;
    }

    private static void apart(TestContext ctx) {
        try (var sim = new VfxSim(smoke()); var other = new VFXInstance(sim.program)) {
            other.reset(1);
            other.set("thickness", 1f);
            sim.run(0.1);
            other.advance(0.1, new VFXPose(new Matrix4f(), new Vector3d()), true);
            VFXScheduler.flush();
            near(ctx, "one", 7, grid(sim.instance).settings().look().thickness(), 0);
            near(ctx, "the other", 1, grid(other).settings().look().thickness(), 0);
        }
    }

    private static void kinds(TestContext ctx) {
        var graph = new VFXGraph(false);
        var output = VfxSmokeScenario.calm(graph).output;
        graph.expose("all", TypeHandles.INT, 3, output, SmokeOutputContext.WIND);
        graph.read("all", output, SmokeOutputContext.THICKNESS);
        graph.expose("color", TypeHandles.COLOR, 0xFF00FF00, output, SmokeOutputContext.HOT);
        try (var sim = new VfxSim(graph)) {
            var grid = grid(sim.run(0.1).instance);
            equal(ctx, "one number for all of a vector", new Vector3f(3), grid.settings().gas().wind());
            near(ctx, "a whole number", 3, grid.settings().look().thickness(), 0);
            near(ctx, "a colour without intensity", 1, grid.settings().look().hot().y - grid.settings().look().hot().x, 1e-3);
            sim.instance.set("all", Float.NaN);
            equal(ctx, "nothing that breaks the gas", new Vector3f(), grid.settings().gas().wind());
        }
    }

    private static void liquids(TestContext ctx) {
        var graph = new VFXGraph(false);
        var output = new VfxGraphs(graph, LiquidOutputContext.class).burst(4).output;
        graph.expose("tint", TypeHandles.HDR_COLOR, new HDRColor(1, 0, 0, 1, 1), output, LiquidOutputContext.TINT);
        graph.expose("murk", TypeHandles.FLOAT, 2f, output, LiquidOutputContext.MURK);
        try (var sim = new VfxSim(graph)) {
            var system = sim.run(0.1).instance.systems().getFirst();
            var source = system.program().system().outputs().getFirst().liquid();
            LiquidLook look = source.of(sim.instance);
            near(ctx, "red", 1, look.clear().tint().x - look.clear().tint().y, 1e-3);
            near(ctx, "murky", 2, look.clear().murk(), 0);
            sim.instance.set("tint", new HDRColor(0, 0, 1, 1, 1));
            sim.instance.set("murk", 9f);
            look = source.of(sim.instance);
            near(ctx, "blue while it plays", 1, look.clear().tint().z - look.clear().tint().x, 1e-3);
            near(ctx, "murkier", 9, look.clear().murk(), 0);
        }
    }

    private static void tuned(TestContext ctx) {
        var graph = smoke();
        try (var sim = VfxSim.tunable(graph)) {
            var grid = grid(sim.run(0.1).instance);
            graph.graphModel.getGraphVariableModels().stream().filter(variable -> variable.getName().equals("thickness")).findFirst().orElseThrow()
                    .getInitializationModel().setValue(4f);
            ctx.check("taken over", sim.program.tune(VFXCompiler.compile(graph, Set.of(), true)));
            near(ctx, "another default of the variable", 4, grid.settings().look().thickness(), 0);
        }
    }

    private static void computed(TestContext ctx) {
        var graph = new VFXGraph(false);
        var output = VfxSmokeScenario.calm(graph).output;
        var time = graph.addNode(EffectTimeNode.class, 0, 0);
        graph.connect(time, "time", output, SmokeOutputContext.THICKNESS);
        var errors = VFXCompiler.compile(graph).errors();
        ctx.check("it says so", errors.stream().anyMatch(error -> error.reason() != null && error.reason().getContents() instanceof TranslatableContents text
                && text.getKey().equals("vfx.error.one_for_all")), "vfx.error.one_for_all", errors);
    }
}
