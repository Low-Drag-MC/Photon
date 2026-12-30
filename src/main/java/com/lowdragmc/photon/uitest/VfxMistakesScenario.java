package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.nodes.lighting.LightUboNode;
import com.lowdragmc.kilagraph.rendertype.nodes.logic.ExpressionNode;
import com.lowdragmc.kilagraph.rendertype.nodes.scene.GlobalsUboNode;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.compiler.VFXCompiler;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.CustomBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.NeighborsNode;
import com.lowdragmc.photon.client.vfx.graph.operator.NoiseNode;
import com.lowdragmc.photon.client.vfx.graph.operator.OtherParticleNode;
import com.lowdragmc.photon.client.vfx.graph.operator.SpawnStateNode;
import com.lowdragmc.photon.client.vfx.runtime.VFXProgram;
import java.util.List;
import net.minecraft.network.chat.contents.TranslatableContents;

/** What can be wrong with a graph is said, about the right node, and never takes anything else down. */
@LDLRegisterClient(name = "vfx_mistakes", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxMistakesScenario implements UIScenario {
    @Override
    public void define(ScenarioBuilder s) {
        s.step("a second update", ctx -> {
                    var graph = new VFXGraph(false);
                    var system = new VfxGraphs(graph).burst(1);
                    var second = graph.addContext(UpdateContext.class, 0, 0);
                    graph.flow(system.initialize, second);
                    expect(ctx, graph, "vfx.error.second_update", second);
                })
                .step("the source after birth", ctx -> {
                    var graph = new VFXGraph(false);
                    var system = new VfxGraphs(graph).burst(1);
                    expect(ctx, graph, "vfx.error.no_source", read(graph, GetAttributeNode.SOURCE, system.update));
                })
                .step("a particle where there is none", ctx -> {
                    var graph = new VFXGraph(false);
                    var system = new VfxGraphs(graph).rate(5);
                    var get = graph.addNode(GetAttributeNode.class, 0, 0);
                    VFXGraph.setOption(get, AttributeOption.ATTRIBUTE, "size");
                    graph.connect(get, GetAttributeNode.VALUE, (NodeModel) system.spawn.getBlocks().getFirst(), "rate");
                    expect(ctx, graph, "vfx.error.no_particle", get);
                })
                .step("another system that is not there", ctx -> {
                    var graph = new VFXGraph(false);
                    var system = new VfxGraphs(graph).burst(1);
                    var other = graph.addNode(OtherParticleNode.class, 0, 0);
                    VFXGraph.setOption(other, OtherParticleNode.SYSTEM, "nobody");
                    graph.connect(other, "value", graph.addBlock(system.update, SetAttributeBlock.Size.class), "value");
                    expect(ctx, graph, "vfx.error.no_system", other);
                })
                .step("the spawner's state outside of it", ctx -> {
                    var graph = new VFXGraph(false);
                    var system = new VfxGraphs(graph).burst(1);
                    var state = graph.addNode(SpawnStateNode.class, 0, 0);
                    graph.connect(state, "time", graph.addBlock(system.update, SetAttributeBlock.Size.class), "value");
                    expect(ctx, graph, "vfx.error.spawn_only", state);
                })
                .step("neighbours before there are any", ctx -> {
                    var graph = new VFXGraph(false);
                    var system = new VfxGraphs(graph).burst(1);
                    var neighbors = graph.addNode(NeighborsNode.class, 0, 0);
                    graph.connect(neighbors, "distance", graph.addBlock(system.initialize, SetAttributeBlock.Size.class), "value");
                    expect(ctx, graph, "vfx.error.update_only", neighbors);
                })
                .step("what only a draw call has", ctx -> {
                    var graph = new VFXGraph(false);
                    var system = new VfxGraphs(graph).burst(1);
                    var globals = graph.addNode(GlobalsUboNode.class, 0, 0);
                    graph.connect(globals, "GameTime", graph.addBlock(system.update, SetAttributeBlock.Size.class), "value");
                    ctx.check("nothing of it is read", VFXCompiler.compile(graph).errors().isEmpty(), "no error", VFXCompiler.compile(graph).errors());
                    graph.connect(globals, "GlintAlpha", graph.addBlock(system.update, SetAttributeBlock.Size.class), "value");
                    expect(ctx, graph, "rendertypegraph.error.draw_only_input", globals);
                    graph = new VFXGraph(false);
                    system = new VfxGraphs(graph).burst(1);
                    var light = graph.addNode(LightUboNode.class, 0, 0);
                    graph.connect(light, "Light0_Direction", graph.addBlock(system.update, SetAttributeBlock.Velocity.class), "value");
                    expect(ctx, graph, "rendertypegraph.error.draw_only_input", light);
                })
                .step("wires in a loop", ctx -> {
                    var graph = new VFXGraph(false);
                    var system = new VfxGraphs(graph).burst(1);
                    var a = graph.addNode(NoiseNode.class, 0, 0);
                    var b = graph.addNode(NoiseNode.class, 0, 0);
                    graph.connect(a, "value", b, "frequency");
                    graph.connect(b, "value", a, "frequency");
                    graph.connect(b, "value", graph.addBlock(system.update, SetAttributeBlock.Size.class), "value");
                    expect(ctx, graph, "rendertypegraph.error.cycle", b);
                })
                .step("code the driver does not take", ctx -> {
                    var graph = new VFXGraph(false);
                    var system = new VfxGraphs(graph).burst(1);
                    var block = graph.addBlock(system.update, CustomBlock.class);
                    VFXGraph.setOption(block, CustomBlock.SPEC, ExpressionNode.toJson(new ExpressionNode.ExpressionSpec(List.of(), List.of(),
                            "float a = 1.0;\nfloat b = a + nobody;")));
                    ctx.check("the graph itself is fine", VFXCompiler.compile(graph).errors().isEmpty());
                    var program = VFXProgram.build(graph);
                    ctx.check("the program says what is wrong", !program.problems().isEmpty(), "> 0", 0);
                    ctx.check("and plays nothing", program.systems().isEmpty(), 0, program.systems().size());
                    ctx.log(program.problems().toString());
                    var problem = program.problems().getFirst();
                    ctx.check("at the node with the code", block.getUid().equals(problem.node()), block.getUid(), problem.node());
                    ctx.check("and at its line", problem.text().getContents() instanceof TranslatableContents text
                            && text.getArgs()[0].equals(2), 2, problem);
                })
                .step("a library that is not there", ctx -> {
                    for (var name : List.of("photon:vfx/nobody.glsl", "photon:No Name")) {
                        var graph = new VFXGraph(false);
                        var block = graph.addBlock(new VfxGraphs(graph).burst(1).update, CustomBlock.class);
                        VFXGraph.setOption(block, CustomBlock.SPEC, ExpressionNode.toJson(new ExpressionNode.ExpressionSpec(List.of(), List.of(),
                                "float a = 1.0;\n#moj_import <" + name + ">")));
                        var program = VFXProgram.build(graph);
                        ctx.check("the program says what is wrong", program.problems().size() == 1, 1, program.problems());
                        var problem = program.problems().getFirst();
                        ctx.check("at the node that asks for it", block.getUid().equals(problem.node()), block.getUid(), problem.node());
                        ctx.check("by name", problem.toString().contains(name), name, problem);
                    }
                })
                .step("code with a brace too many", ctx -> {
                    var graph = new VFXGraph(false);
                    var block = graph.addBlock(new VfxGraphs(graph).burst(1).update, CustomBlock.class);
                    for (var code : List.of("}", "{", "} void main() {", "float a = 1.0; /* and on", "if (true) { // }")) {
                        VFXGraph.setOption(block, CustomBlock.SPEC, ExpressionNode.toJson(new ExpressionNode.ExpressionSpec(List.of(), List.of(), code)));
                        expect(ctx, graph, "vfx.error.braces", block);
                    }
                    for (var code : List.of("", "// }", "/* { */", "if (true) { /* } */ } // {", "float a = 1.0; // the end")) {
                        VFXGraph.setOption(block, CustomBlock.SPEC, ExpressionNode.toJson(new ExpressionNode.ExpressionSpec(List.of(), List.of(), code)));
                        var problems = VFXProgram.build(graph).problems();
                        ctx.check("fine: " + code, problems.isEmpty(), "no problem", problems);
                    }
                })
                .step("code with functions of its own", ctx -> {
                    for (var functions : List.of("float twice(float v) { return v * 2.0; }", "float twice(float v) { return v * 2.0;")) {
                        var graph = new VFXGraph(false);
                        var system = new VfxGraphs(graph).burst(1);
                        NodeModel block = null;
                        for (int i = 0; i < 2; i++) {
                            var each = graph.addBlock(system.update, CustomBlock.class);
                            if (block == null) block = each;
                            VFXGraph.setOption(each, CustomBlock.SPEC, ExpressionNode.toJson(new ExpressionNode.ExpressionSpec(List.of(),
                                    List.of(new ExpressionNode.PortSpec("heat", "FLOAT")), "heat = twice(heat);", functions)));
                        }
                        if (functions.endsWith("}")) ctx.check("two blocks share it", VFXProgram.build(graph).problems().isEmpty(), "no problem", VFXProgram.build(graph).problems());
                        else expect(ctx, graph, "vfx.error.braces", block);
                    }
                })
                .step("one name for two kinds of numbers", ctx -> {
                    var graph = new VFXGraph(false);
                    var system = new VfxGraphs(graph).burst(1);
                    NodeModel block = null;
                    for (var type : List.of("FLOAT", "VEC3")) {
                        block = graph.addBlock(system.update, CustomBlock.class);
                        VFXGraph.setOption(block, CustomBlock.SPEC, ExpressionNode.toJson(new ExpressionNode.ExpressionSpec(List.of(),
                                List.of(new ExpressionNode.PortSpec("heat", type)), "heat *= 0.5;")));
                    }
                    expect(ctx, graph, "vfx.error.attribute_type", block);
                })
                .step("nothing broke outside", ctx -> ctx.check("no error in OpenGL", VfxTest.glError() == 0));
    }

    /** An attribute of {@code from} given to a block of {@code to}. */
    private static NodeModel read(VFXGraph graph, String from, ContextNodeModel to) {
        var get = graph.addNode(GetAttributeNode.class, 0, 0);
        VFXGraph.setOption(get, AttributeOption.ATTRIBUTE, "size");
        VFXGraph.setOption(get, GetAttributeNode.FROM, from);
        graph.connect(get, GetAttributeNode.VALUE, graph.addBlock(to, SetAttributeBlock.Size.class), "value");
        return get;
    }

    private static void expect(TestContext ctx, VFXGraph graph, String key, NodeModel at) {
        var errors = VFXCompiler.compile(graph).errors();
        var found = errors.stream().filter(error -> error.reason() != null
                && error.reason().getContents() instanceof TranslatableContents text && text.getKey().equals(key)).findFirst().orElse(null);
        ctx.check("is reported", found != null, key, errors);
        if (found != null) ctx.check("where it is", at.getUid().equals(found.nodeUid()), at.getUid(), found.nodeUid());
    }
}
