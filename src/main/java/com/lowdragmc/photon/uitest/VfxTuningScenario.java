package com.lowdragmc.photon.uitest;

import static com.lowdragmc.photon.uitest.VfxEditing.equal;
import static com.lowdragmc.photon.uitest.VfxEditing.view;
import static com.lowdragmc.photon.uitest.VfxSim.*;
import static com.lowdragmc.photon.uitest.VfxSimulationScenario.near;

import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.ModelState;
import com.lowdragmc.photon.client.vfx.graph.EmitterTemplates;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.block.LiquidBlock;
import com.lowdragmc.photon.client.vfx.liquid.LiquidGrid;
import java.util.Comparator;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.CurveValue;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.GradientValue;
import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.gui.ui.style.StylesheetManager;
import com.lowdragmc.lowdraglib2.math.GradientColor;
import com.lowdragmc.lowdraglib2.math.curve.ExplicitCubicBezierCurve2;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.compiler.VFXCompiler;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import com.lowdragmc.photon.client.vfx.graph.gui.VFXPreviewTool;
import com.lowdragmc.photon.client.vfx.runtime.VFXProgram;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** Numbers of a graph that change while it plays, without its shaders being built again. */
@LDLRegisterClient(name = "vfx_tuning", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxTuningScenario implements UIScenario {

    @Override
    public void configure(ScenarioOptions options) {
        options.scenarioTimeoutMs(300_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("the same as in the code", VfxTuningScenario::alike)
                .step("a change reaches what plays", VfxTuningScenario::changes)
                .step("colours and curves", VfxTuningScenario::shapes)
                .step("gas", VfxTuningScenario::gas)
                .step("liquids", VfxTuningScenario::liquids)
                .step("more than numbers", VfxTuningScenario::more)
                .step("very many", VfxTuningScenario::full);
        for (var preset : VFXPresets.all().entrySet()) {
            s.step(preset.getKey(), ctx -> preset(ctx, preset.getKey(), preset.getValue().get())).timeoutMs(30_000).ticks(1);
        }
        edited(s);
        s.teardown("clean up", ctx -> {
            ctx.mc().setScreen(null);
            VfxTest.clean();
        });
    }

    // ---- values ------------------------------------------------------------------------------

    private static VFXGraph fountain(float speed) {
        var graph = new VFXGraph(false);
        var system = new VfxGraphs(graph).capacity(1000).rate(100).startBetween(SetAttributeBlock.Velocity.class, new Vector3f(-1, speed, -1), new Vector3f(1, speed, 1))
                .start(SetAttributeBlock.Lifetime.class, 4f);
        VFXGraph.setInput(system.each(GravityBlock.class), "force", new Vector3f(0, -3, 0));
        return graph;
    }

    private static void alike(TestContext ctx) {
        var graph = fountain(5);
        try (var written = new VfxSim(graph); var beside = VfxSim.tunable(graph)) {
            var some = byBirth(written.run(1.5).particles());
            var others = byBirth(beside.run(1.5).particles());
            equal(ctx, "as many", some.size(), others.size());
            double most = 0;
            for (int i = 0; i < Math.min(some.size(), others.size()); i++) {
                for (int axis = 0; axis < 3; axis++) most = Math.max(most, Math.abs(some.get(i).get("position", axis) - others.get(i).get("position", axis)));
            }
            near(ctx, "in the same places", 0, most, 1e-3);
        }
    }

    /** Which slot each has got among those of one step is up to the GPU. */
    private static List<Particle> byBirth(List<Particle> particles) {
        return particles.stream().sorted(Comparator.comparingDouble(p -> p.get("particleId"))).toList();
    }

    private static void changes(TestContext ctx) {
        var graph = fountain(5);
        try (var sim = VfxSim.tunable(graph)) {
            sim.run(1);
            ctx.check("taken over", sim.program.tune(compiled(fountainLike(graph, 9))));
            var particles = sim.run(0.5).particles();
            near(ctx, "none was lost", 150, particles.size(), 1);
            near(ctx, "the old ones go on", 5, mean(young(particles, false), p -> p.get("velocity", 1) + 3 * p.get("age")), 1e-2);
            near(ctx, "the new ones have the new speed", 9, mean(young(particles, true), p -> p.get("velocity", 1) + 3 * p.get("age")), 1e-2);
        }
    }

    private static List<Particle> young(List<Particle> particles, boolean young) {
        return particles.stream().filter(p -> p.get("age") < 0.48 == young).filter(p -> young || p.get("age") > 0.52).toList();
    }

    /** The same graph, with the same nodes. */
    private static VFXGraph fountainLike(VFXGraph graph, float speed) {
        var copy = copy(graph);
        for (var node : nodes(copy, "a")) {
            VFXGraph.setInput(node, "a", new Vector3f(-1, speed, -1));
            VFXGraph.setInput(node, "b", new Vector3f(1, speed, 1));
        }
        return copy;
    }

    private static VFXGraph copy(VFXGraph graph) {
        var copy = new VFXGraph(false);
        copy.graphModel.deserializeNBT(Platform.getFrozenRegistry(), graph.graphModel.serializeNBT(Platform.getFrozenRegistry()));
        return copy;
    }

    private static List<NodeModel> nodes(VFXGraph graph, String input) {
        return graph.graphModel.getNodeModels().stream().filter(ContextNodeModel.class::isInstance)
                .map(ContextNodeModel.class::cast).flatMap(context -> context.getBlocks().stream())
                .map(NodeModel.class::cast).filter(node -> node.getInputsById().containsKey(input)).toList();
    }

    private static CompiledVFX compiled(VFXGraph graph) {
        return VFXCompiler.compile(graph, Set.of(), true);
    }

    private static void shapes(TestContext ctx) {
        var graph = new VFXGraph(false);
        var system = new VfxGraphs(graph).burst(1).start(SetAttributeBlock.Lifetime.class, 10f);
        var size = system.each(AttributeOverLifeBlock.class);
        VFXGraph.setOption(size, AttributeOption.ATTRIBUTE, "size");
        VFXGraph.setOption(size, Composition.OPTION, Composition.OVERWRITE);
        VFXGraph.setInput(size, "from", 0f);
        VFXGraph.setInput(size, "to", 1f);
        VFXGraph.setInput(size, "curve", new CurveValue(List.of(level(0.25f)), 0, 4));
        var color = system.each(AttributeOverLifeBlock.class);
        VFXGraph.setOption(color, AttributeOption.ATTRIBUTE, "color");
        VFXGraph.setOption(color, Composition.OPTION, Composition.OVERWRITE);
        VFXGraph.setInput(color, "gradient", new GradientValue(new GradientColor(0xFFFF0000, 0xFFFF0000), GradientValue.defaultValue().mode()));
        try (var sim = VfxSim.tunable(graph)) {
            var before = sim.run(1).particles().getFirst();
            VFXGraph.setInput(size, "curve", new CurveValue(List.of(level(0.75f)), 0, 8));
            VFXGraph.setInput(color, "gradient", new GradientValue(new GradientColor(0xFF00FF00, 0xFF00FF00), GradientValue.defaultValue().mode()));
            ctx.check("taken over", sim.program.tune(compiled(graph)));
            var after = sim.run(0.1).particles().getFirst();
            near(ctx, "the curve", 1, before.get("size", 0), 1e-3);
            near(ctx, "another", 6, after.get("size", 0), 1e-3);
            near(ctx, "red", 1, before.get("color", 0) - before.get("color", 1), 1e-3);
            near(ctx, "green", 1, after.get("color", 1) - after.get("color", 0), 1e-3);
        }
    }

    private static ExplicitCubicBezierCurve2 level(float at) {
        return new ExplicitCubicBezierCurve2(new Vector2f(0, at), new Vector2f(0.3f, at), new Vector2f(0.7f, at), new Vector2f(1, at));
    }

    private static void gas(TestContext ctx) {
        var graph = new VFXGraph(false);
        var system = new VfxGraphs(graph, SmokeOutputContext.class).burst(4);
        VFXGraph.setOption(system.output, SmokeOutputContext.RESOLUTION, 16);
        try (var sim = VfxSim.tunable(graph)) {
            sim.run(0.2);
            var grid = sim.instance.systems().getFirst().smokes().getFirst();
            VFXGraph.setOption(system.output, SmokeOutputContext.BUOYANCY, 17f);
            ctx.check("taken over", sim.program.tune(compiled(graph)));
            near(ctx, "it rises faster from now on", 17, grid.settings().gas().buoyancy(), 0);
            VFXGraph.setOption(system.output, SmokeOutputContext.RESOLUTION, 32);
            ctx.check("other cells are another gas", !sim.program.tune(compiled(graph)));
        }
    }

    private static void liquids(TestContext ctx) {
        var graph = new VFXGraph(false);
        EmitterTemplates.all().get("water").accept(graph.system());
        var liquid = VFXOutline.of(graph).emitters().getFirst().updates().stream().flatMap(update -> update.getBlocks().stream())
                .filter(block -> block.getNodeOptionById(LiquidBlock.COHESION) != null).findFirst().orElseThrow();
        try (var sim = VfxSim.tunable(graph)) {
            sim.run(0.2);
            LiquidGrid grid = sim.instance.systems().getFirst().existing(LiquidGrid.class);
            VFXGraph.setOption(liquid, LiquidBlock.COHESION, 0.7f);
            ctx.check("a liquid too", sim.program.tune(compiled(graph)));
            sim.run(0.2);
            near(ctx, "it holds together better from now on", 0.7, grid.settings().cohesion(), 1e-6);
            VFXGraph.setOption(liquid, LiquidBlock.MATERIAL, LiquidBlock.SAND);
            ctx.check("sand is something else", !sim.program.tune(compiled(graph)));
        }
    }

    private static void more(TestContext ctx) {
        var graph = fountain(5);
        var program = VFXProgram.build(compiled(graph));
        ctx.check("nothing new is fine", program.tune(compiled(copy(graph))));
        ctx.check("never one with its numbers in the code", !program.tune(VFXCompiler.compile(graph, Set.of(), false)));
        var larger = copy(graph);
        larger.graphModel.getNodeModels().stream().filter(node -> node instanceof NodeModel model && model.getNodeOptionById(InitializeContext.CAPACITY) != null)
                .forEach(node -> VFXGraph.setOption((NodeModel) node, InitializeContext.CAPACITY, 2000));
        ctx.check("room for more is another program", !program.tune(compiled(larger)));
        var longer = copy(graph);
        new VfxGraphs(longer).burst(1);
        ctx.check("so is one more emitter", !program.tune(compiled(longer)));
        var broken = copy(graph);
        nodes(broken, "a").forEach(node -> node.setState(ModelState.DISABLED));
        ctx.check("and one module less", !program.tune(compiled(broken)));
    }

    /** More than there is room for: the rest is written into the code. */
    private static void full(TestContext ctx) {
        var graph = new VFXGraph(false);
        var system = new VfxGraphs(graph).burst(1);
        for (int i = 0; i < 1100; i++) {
            var block = system.each(SetAttributeBlock.Size.class);
            VFXGraph.setOption(block, Composition.OPTION, Composition.ADD);
            VFXGraph.setInput(block, "value", 0.001f);
        }
        try (var written = new VfxSim(graph); var beside = VfxSim.tunable(graph)) {
            double size = beside.run(0.2).particles().getFirst().get("size");
            ctx.check("they count", size > 2, "> 2", size);
            near(ctx, "all of them", written.run(0.2).particles().getFirst().get("size"), size, 1e-3);
        }
    }

    // ---- presets -----------------------------------------------------------------------------

    private static void preset(TestContext ctx, String name, VFXGraph graph) {
        long began = System.nanoTime();
        var tunable = compiled(graph);
        long took = System.nanoTime() - began;
        var program = VFXProgram.build(tunable);
        ctx.check("it builds", program.problems().isEmpty(), List.of(), program.problems());
        ctx.check("it is like itself", program.tune(compiled(graph)));
        ctx.log(name + " takes " + took / 1_000_000 + " ms to compile");
    }

    // ---- the editor --------------------------------------------------------------------------

    private static void edited(ScenarioBuilder s) {
        VfxEditing.open(s, "tuning", () -> fountain(5), StylesheetManager.ORE_MERGED);
        s.waitUntil("the preview plays", ctx -> alive(ctx) > 60).step("a number moves", ctx -> {
            ctx.put("instance", preview(ctx).instance());
            ctx.put("program", preview(ctx).instance().program());
            // if it had to build anything, this would be the end of it
            VFXProgram.hold(true);
        });
        for (int i = 0; i < 12; i++) {
            float speed = 5 + i;
            s.step("to " + speed, ctx -> set(ctx, speed)).ticks(1);
        }
        s.step("it plays on", ctx -> {
            ctx.check("the same effect", preview(ctx).instance() == ctx.get("instance"));
            near(ctx, "with the new speed", 16, newest(ctx), 0.5);
        }).ticks(20).screenshot("tuned").step("and does not begin again", ctx -> {
            ctx.check("the same effect", preview(ctx).instance() == ctx.get("instance"));
            ctx.check("without a new program", preview(ctx).getShown().program() == ctx.get("program"));
        }).step("pause it", ctx -> {
            preview(ctx).setPaused(true);
            ctx.put("at", preview(ctx).seconds());
            preview(ctx).seek(2);
        }).waitUntil("two seconds in", ctx -> preview(ctx).seconds() == 2 && preview(ctx).instance() != null && preview(ctx).instance().clock() > 1.9)
                .step("another number", ctx -> set(ctx, 1)).ticks(4).waitUntil("the same moment again", ctx -> preview(ctx).seconds() == 2 && preview(ctx).instance().clock() > 1.9)
                .step("as if it had been so all along", ctx -> near(ctx, "speed", 1, oldest(ctx), 0.1));

        s.step("a single burst", ctx -> {
            VFXProgram.hold(false);
            preview(ctx).setPaused(false);
        });
        VfxEditing.again(s, "tuning", () -> burst(40), StylesheetManager.ORE_MERGED);
        s.waitUntil("it is there", ctx -> alive(ctx) == 40).ticks(10).step("more of them", ctx -> {
            ctx.put("program", preview(ctx).getShown().program());
            VFXProgram.hold(true);
            view(ctx).edit(() -> nodes(VfxEditing.graph(ctx), "count").forEach(node -> VFXGraph.setInput(node, "count", 80f)));
        }).waitUntil("it began again", ctx -> alive(ctx) == 80).step("with what there was", ctx -> {
            ctx.check("the same program", preview(ctx).getShown().program() == ctx.get("program"));
            VFXProgram.hold(false);
        });
    }

    private static VFXGraph burst(int count) {
        var graph = new VFXGraph(false);
        new VfxGraphs(graph).capacity(1000 + ThreadLocalRandom.current().nextInt(9000)).burst(count).start(SetAttributeBlock.Lifetime.class, 30f)
                .start(SetAttributeBlock.Color.class, new Vector4f(1, 0.5f, 0.2f, 1));
        return graph;
    }

    private static void set(TestContext ctx, float speed) {
        view(ctx).edit(() -> {
            for (var node : nodes(VfxEditing.graph(ctx), "a")) {
                VFXGraph.setInput(node, "a", new Vector3f(-1, speed, -1));
                VFXGraph.setInput(node, "b", new Vector3f(1, speed, 1));
            }
        });
    }

    private static double newest(TestContext ctx) {
        return VfxSim.particles(preview(ctx).instance(), 0).stream().min(Comparator.comparingDouble(p -> p.get("age"))).orElseThrow().get("velocity", 1);
    }

    private static double oldest(TestContext ctx) {
        var oldest = VfxSim.particles(preview(ctx).instance(), 0).stream().max(Comparator.comparingDouble(p -> p.get("age"))).orElseThrow();
        return oldest.get("velocity", 1) + 3 * oldest.get("age");
    }

    private static VFXPreviewTool preview(TestContext ctx) {
        return view(ctx).getPreviewTool();
    }

    private static int alive(TestContext ctx) {
        var instance = preview(ctx).instance();
        return instance == null ? 0 : instance.alive();
    }
}
