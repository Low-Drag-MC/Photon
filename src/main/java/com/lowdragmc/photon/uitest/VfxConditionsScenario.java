package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.nodes.logic.CompareNode;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.ModelState;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.BlockNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VFXBlock;
import com.lowdragmc.photon.client.vfx.graph.group.GroupEdits;
import com.lowdragmc.photon.client.vfx.graph.operator.ChanceNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import java.util.List;
import java.util.function.BiConsumer;
import org.joml.Vector2f;

import static com.lowdragmc.photon.uitest.VfxEditing.*;
import static com.lowdragmc.photon.uitest.VfxSim.*;
import static com.lowdragmc.photon.uitest.VfxSimulationScenario.near;

/** Modules that do something only when they are told to. */
@LDLRegisterClient(name = "vfx_conditions", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxConditionsScenario implements UIScenario {
    private static final String SIZE = "size";

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "vfx", "editor").requiresWorld(true);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("some of the particles", VfxConditionsScenario::some)
                .step("never, without a wire", VfxConditionsScenario::never)
                .step("a spawner for a while", VfxConditionsScenario::spawning)
                .step("a group, and its modules once they are unpacked", VfxConditionsScenario::groups);
        open(s, "the default graph", () -> {
            var graph = new VFXGraph();
            graph.arrange();
            return graph;
        });
        s.click("the eye of a module, with the right button", ctx -> inside(view(ctx).getModelElement(module(ctx)), EYE), 1)
                .frames(5)
                .screenshot("when");
        menu(s, text("vfx.port.only_when"), text("photon.vfx.editor.source.compare"), text("photon.vfx.editor.source.age"));
        s.ticks(20)
                .step("it depends on how old they are", ctx -> {
                    var source = VFXOutline.sourceOf(VFXBlock.dependsOn(module(ctx)));
                    ctx.check("a comparison", source != null && VFXGraph.nodeOf(source.getNodeModel()) instanceof CompareNode, "compare", source);
                    ctx.check("that says so on its eye", inside(view(ctx).getModelElement(module(ctx)), EYE).getStyle().tooltips().asList().stream().anyMatch(line -> line.getString().contains("ƒ")));
                    select(ctx, List.of(module(ctx)));
                })
                .frames(5)
                .screenshot("depends")
                .step("and first in its settings", ctx -> configurator(ctx, "vfx.port.only_when"))
                .step("everything is translated", VfxEditing::translated)
                .click("the eye again", ctx -> inside(view(ctx).getModelElement(module(ctx)), EYE), 1)
                .frames(5);
        menu(s, text("photon.vfx.editor.never"));
        s.step("switched off", ctx -> equal(ctx, "state", ModelState.DISABLED, module(ctx).getState()))
                .click("and again", ctx -> inside(view(ctx).getModelElement(module(ctx)), EYE), 1)
                .frames(5);
        menu(s, text("photon.vfx.editor.always"));
        s.step("as at first", ctx -> {
                    equal(ctx, "state", ModelState.ENABLED, module(ctx).getState());
                    ctx.check("nothing asked", VFXBlock.isUnset(VFXBlock.dependsOn(module(ctx))));
                    ctx.check("nothing left over", graph(ctx).graphModel.getNodeModels().stream().noneMatch(node -> VFXGraph.nodeOf(node) instanceof CompareNode));
                })
                .teardown("close it", ctx -> {
                    ctx.mc().setScreen(null);
                    VfxTest.clean();
                });
    }

    private static BlockNodeModel module(TestContext ctx) {
        return emitters(ctx).getFirst().initialize().getBlocks().getFirst();
    }

    /** One that is true for ids up to {@code last}. */
    private static void upTo(VFXGraph graph, NodeModel module, float last) {
        var id = graph.addNode(GetAttributeNode.class, 0, 0);
        VFXGraph.setOption(id, AttributeOption.ATTRIBUTE, "particleId");
        less(graph, id, GetAttributeNode.VALUE, last + 0.5f, module);
    }

    private static void less(VFXGraph graph, NodeModel from, String output, float than, NodeModel module) {
        var less = graph.addNode(CompareNode.class, 0, 0);
        VFXGraph.setOption(less, "op", "less");
        VFXGraph.setInput(less, "b", than);
        graph.connect(from, output, less, "a");
        graph.connect(less, "out", module, VFXBlock.ONLY_WHEN);
    }

    private static VfxSim hundred(BiConsumer<VFXGraph, VfxGraphs> with) {
        return new VfxSim(graph -> {
            var system = new VfxGraphs(graph).burst(100).start(SetAttributeBlock.Lifetime.class, 100f).start(SetAttributeBlock.Size.class, 1f);
            with.accept(graph, system);
        });
    }

    private static BlockNodeModel resize(VFXGraph graph, VfxGraphs system, boolean once, float size) {
        var block = (BlockNodeModel) (once ? graph.addBlock(system.initialize, SetAttributeBlock.Size.class) : system.each(SetAttributeBlock.Size.class));
        VFXGraph.setInput(block, "value", size);
        return block;
    }

    private static double sized(VfxSim sim, float size) {
        return sim.particles().stream().filter(particle -> Math.abs(particle.get(SIZE) - size) < 1e-4).count();
    }

    private static void some(TestContext ctx) {
        for (var once : new boolean[]{true, false}) {
            try (var sim = hundred((graph, system) -> upTo(graph, resize(graph, system, once, 3), 29))) {
                sim.run(0.2);
                near(ctx, once ? "born bigger" : "made bigger", 30, sized(sim, 3), 0);
                near(ctx, "the others as they were", 70, sized(sim, 1), 0);
            }
        }
        try (var sim = hundred((graph, system) -> {
            var chance = graph.addNode(ChanceNode.class, 0, 0);
            VFXGraph.setInput(chance, "chance", 0.3f);
            graph.connect(chance, "yes", resize(graph, system, true, 3), VFXBlock.ONLY_WHEN);
        })) {
            sim.run(0.2);
            near(ctx, "by chance", 30, sized(sim, 3), 23);
        }
    }

    private static void never(TestContext ctx) {
        try (var sim = hundred((graph, system) -> VFXGraph.setInput(resize(graph, system, true, 3), VFXBlock.ONLY_WHEN, false))) {
            sim.run(0.2);
            near(ctx, "as they were", 100, sized(sim, 1), 0);
        }
    }

    private static void spawning(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).rate(100).start(SetAttributeBlock.Lifetime.class, 100f);
            var time = graph.addNode(EffectTimeNode.class, 0, 0);
            less(graph, time, "time", 0.5f, system.spawn.getBlocks().getFirst());
        })) {
            near(ctx, "half a second of them", 50, sim.run(1).particles().size(), 6);
            near(ctx, "no more later", 50, sim.run(1).particles().size(), 6);
        }
    }

    private static void groups(TestContext ctx) {
        for (var unpacked : new boolean[]{false, true}) {
            try (var sim = hundred((graph, system) -> {
                var group = new GroupEdits(graph).create("grow", new Vector2f());
                VFXGraph.setInput(graph.addBlock(group.model(), SetAttributeBlock.Size.class), "value", 3f);
                var second = graph.addBlock(group.model(), SetAttributeBlock.Size.class);
                VFXGraph.setInput(second, "value", 5f);
                upTo(graph, second, 9);
                var use = new GroupEdits(graph).use(group, system.initialize, -1);
                upTo(graph, use, 29);
                if (unpacked) new GroupEdits(graph).unpack(use);
            })) {
                sim.run(0.2);
                var how = unpacked ? "unpacked: " : "";
                near(ctx, how + "both", 10, sized(sim, 5), 0);
                near(ctx, how + "the group alone", 20, sized(sim, 3), 0);
                near(ctx, how + "neither", 70, sized(sim, 1), 0);
            }
        }
    }
}
