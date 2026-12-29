package com.lowdragmc.photon.uitest;

import static com.lowdragmc.photon.uitest.VfxEditing.*;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.CurveValue;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.GraphEditorView;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ElementBounds;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.compiler.VFXCompiler;
import com.lowdragmc.photon.client.vfx.graph.VFXEdits;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;
import java.util.List;
import java.util.Objects;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

/** Where the values of a module come from: chosen beside the cards, and on its own canvas. */
@LDLRegisterClient(name = "vfx_computations", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxComputationsScenario implements UIScenario {
    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true).scenarioTimeoutMs(120_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        open(s, "guardian");
        sources(s);
        canvas(s);
        triggers(s);
        s.teardown("close it", ctx -> ctx.mc().setScreen(null));
    }

    private static void sources(ScenarioBuilder s) {
        s.step("a module with a plain number", ctx -> view(ctx).reveal(drag(ctx)))
                .frames(5);
        source(s, "photon.vfx.editor.source.random");
        s.step("is random now", ctx -> {
                    var source = VFXOutline.sourceOf(drag(ctx).getInputsById().get("drag"));
                    ctx.check("a node of its own", source != null && VFXOutline.of(graph(ctx)).placeOf((AbstractNodeModel) source.getNodeModel()) == drag(ctx));
                    equal(ctx, "at most what it was", 1.1f, value((NodeModel) source.getNodeModel(), "max"));
                    ctx.put("random", source.getNodeModel());
                })
                .screenshot("a source");
        source(s, "photon.vfx.editor.source.curve");
        s.step("follows a curve now", ctx -> {
                    var nodes = VFXOutline.of(graph(ctx)).nodesOf(drag(ctx));
                    equal(ctx, "the curve and the age it is read at", 2, nodes.size());
                    var curve = (CurveValue) value((NodeModel) VFXOutline.sourceOf(drag(ctx).getInputsById().get("drag")).getNodeModel(), "curve");
                    equal(ctx, "up to what it was", 1.1f, curve.upper());
                    ctx.check("the random number is gone", graph(ctx).graphModel.getModel(ctx.<AbstractNodeModel>get("random").getUid()) == null);
                })
                .screenshot("a curve");
        for (var name : List.of("curve_time", "in_and_out", "flicker", "beat")) {
            source(s, "photon.vfx.editor.source.time", "photon.vfx.editor.source." + name);
            s.frames(2).step("goes by the effect's time: " + name, ctx -> {
                var source = (NodeModel) VFXOutline.sourceOf(drag(ctx).getInputsById().get("drag")).getNodeModel();
                equal(ctx, "nodes", name.equals("curve_time") ? 2 : 1, VFXOutline.of(graph(ctx)).nodesOf(drag(ctx)).size());
                equal(ctx, "up to what it was", 1.1f, name.equals("curve_time") ? ((CurveValue) value(source, "curve")).upper() : value(source, "highest"));
                ctx.check("without an error", VFXCompiler.compile(graph(ctx)).errors().isEmpty());
            });
            click(s, UNDO);
        }
        s.step("a module with a vector", ctx -> {
            var placed = emitters(ctx).stream().flatMap(emitter -> emitter.initialize().getBlocks().stream())
                    .filter(module -> module.getInputsById().get("center") instanceof PortModel center && !center.isConnected()).findFirst().orElseThrow();
            view(ctx).reveal(placed);
            ctx.put("placed", placed);
            ctx.put("center", value(placed, "center"));
        }).frames(5).click("its source", ctx -> inside(configurator(ctx, "vfx.port.center"), SOURCE), 0).frames(5);
        menu(s, text("photon.vfx.editor.source.parts"));
        s.frames(3).screenshot("numbers of a vector").step("has a number for each part", ctx -> {
            var source = (NodeModel) VFXOutline.sourceOf(ctx.<NodeModel>get("placed").getInputsById().get("center")).getNodeModel();
            equal(ctx, "as it was", ctx.<Vector3f>get("center"), new Vector3f((Float) value(source, "x"), (Float) value(source, "y"), (Float) value(source, "z")));
        });
        click(s, UNDO);
        s.step("back to the number", ctx -> view(ctx).reveal(drag(ctx))).frames(5);
        source(s, "photon.vfx.editor.source.attribute", "vfx.attribute.mass");
        s.step("is an attribute now", ctx -> equal(ctx, "nodes", 1, VFXOutline.of(graph(ctx)).nodesOf(drag(ctx)).size()));
        source(s, "photon.vfx.editor.source.value");
        s.step("is a number again", ctx -> {
            equal(ctx, "nodes", 0, VFXOutline.of(graph(ctx)).nodesOf(drag(ctx)).size());
            equal(ctx, "as before", 1.1f, value(drag(ctx), "drag"));
            ctx.put("variables", graph(ctx).graphModel.getGraphVariableModels().size());
        });
        source(s, "photon.vfx.editor.source.parameter", "photon.vfx.editor.source.new_parameter");
        s.step("is exposed now", ctx -> {
                    var variables = graph(ctx).graphModel.getGraphVariableModels();
                    equal(ctx, "variables", ctx.<Integer>get("variables") + 1, variables.size());
                    ctx.check("wired", drag(ctx).getInputsById().get("drag").isConnected());
                    ctx.check("with its value", Objects.equals(1.1f, variables.getLast().getInitializationModel().getValue()),
                            1.1f, variables.getLast().getInitializationModel().getValue());
                })
                .screenshot("exposed");
        click(s, UNDO);
        s.step("and not", ctx -> equal(ctx, "variables", ctx.<Integer>get("variables"), graph(ctx).graphModel.getGraphVariableModels().size()));
        source(s, "photon.vfx.editor.source.operator");
        s.frames(5).screenshot("other nodes")
                .step("other nodes are offered", ctx -> ctx.check("some", !ctx.query().withText(text("vfx_noise")).visible().list().isEmpty()))
                .clickAt("nowhere", ctx -> new float[]{ctx.mc().getWindow().getGuiScaledWidth() * 0.3f, ctx.mc().getWindow().getGuiScaledHeight() * 0.9f}, 0)
                .frames(3);
    }

    private static void canvas(ScenarioBuilder s) {
        s.step("let it settle", ctx -> { })
                .ticks(15)
                .step("remember what plays", ctx -> ctx.put("player", view(ctx).getPreviewTool().emitter()));
        twice(s, "a module", ctx -> row(ctx, "dust", "Homeward"));
        s.ticks(8)
                .screenshot("its nodes")
                .step("its nodes are there and nothing else", ctx -> {
                    var module = module(ctx, "dust", "Homeward");
                    ctx.check("opened", view(ctx).getPlace() == module);
                    var outline = VFXOutline.of(graph(ctx));
                    for (var node : outline.nodesOf(module)) ctx.check(node.getTitle().getString(), view(ctx).getModelElement(node) != null);
                    for (var node : outline.sharedBy(module)) ctx.check("from " + node.getTitle().getString(), view(ctx).getModelElement(node) != null);
                    ctx.check("not another", view(ctx).getModelElement(module(ctx, "dust", "Gusts")) == null);
                    for (var node : outline.nodesOf(module)) {
                        var at = ElementBounds.of(view(ctx).getModelElement(node));
                        ctx.check("in view", at.x() >= 0 && at.right() <= ctx.mc().getWindow().getGuiScaledWidth(), "inside", at);
                    }
                    ctx.check("the preview goes on", ctx.get("player") == view(ctx).getPreviewTool().emitter());
                })
                .click("one of them", ctx -> view(ctx).getModelElement(subtract(ctx)), 0)
                .frames(3)
                .screenshot("a node")
                .step("has its parameters beside it", ctx -> {
                    ctx.check("what goes into it", configurator(ctx, "a") != null && configurator(ctx, "b") != null);
                    ctx.check("and where that is from", inside(configurator(ctx, "a"), SOURCE) != null);
                })
                .key(GLFW.GLFW_KEY_DELETE)
                .frames(3)
                .step("can be deleted", ctx -> {
                    ctx.check("gone", subtract(ctx) == null);
                    ctx.check("the module is still there", view(ctx).getModelElement(module(ctx, "dust", "Homeward")) != null);
                });
        click(s, UNDO);
        s.step("and brought back", ctx -> ctx.check("there", view(ctx).getModelElement(subtract(ctx)) != null))
                .step("another node", ctx -> view(ctx).edit(() -> ctx.put("new", graph(ctx).addNode(RandomNode.class, -300, 300))))
                .frames(3)
                .step("is there before it is used", ctx -> {
                    var node = graph(ctx).graphModel.getModel(ctx.<NodeModel>get("new").getUid());
                    ctx.check("shown", node != null && view(ctx).getModelElement(node) != null);
                });
        click(s, UNDO);
        s.step("the module cannot be deleted here", ctx -> view(ctx).reveal(module(ctx, "dust", "Homeward")))
                .key(GLFW.GLFW_KEY_DELETE)
                .frames(3)
                .step("so it is still there", ctx -> ctx.check("there", module(ctx, "dust", "Homeward") != null))
                .click("back", ctx -> inside(view(ctx).header, "__vfx-editor_back__"), 0)
                .ticks(5)
                .screenshot("back")
                .step("with it selected", ctx -> {
                    ctx.check("the emitters", view(ctx).getPlace() == null);
                    ctx.check("selected", view(ctx).isSelected(module(ctx, "dust", "Homeward")));
                })
                .step("a node of another one", ctx -> view(ctx).reveal(VFXOutline.of(graph(ctx)).nodesOf(module(ctx, "bolts", null)).getFirst()))
                .frames(3)
                .step("opens the canvas it is on", ctx -> ctx.check("another", view(ctx).getPlace() == module(ctx, "bolts", null)))
                .step("close it", ctx -> view(ctx).close())
                .frames(3);
    }

    private static void triggers(ScenarioBuilder s) {
        s.step("fireworks", ctx -> ctx.<GraphEditorView>get("view").loadGraph(VFXPresets.all().get("fireworks").get(), tag -> { }))
                .ticks(20)
                .screenshot("fireworks")
                .step("all of it is in sight", ctx -> {
                    float width = ctx.mc().getWindow().getGuiScaledWidth();
                    for (var emitter : VfxEditing.emitters(ctx)) {
                        var at = ElementBounds.of(view(ctx).getModelElement(emitter.initialize()));
                        ctx.check(emitter.name(), at.x() > width * 0.15f && at.right() < width * 0.78f, "between the panels", at);
                    }
                })
                .step("what sets off what", ctx -> {
                    var wires = graph(ctx).graphModel.getWireModels().stream().filter(VFXEdits::isTrigger).toList();
                    ctx.check("there are some", !wires.isEmpty());
                    ctx.check("all shown", wires.stream().allMatch(wire -> view(ctx).getModelElement(wire) != null));
                    ctx.put("wires", wires.size());
                    ctx.put("first", wires.getFirst().getToPort().getNodeModel().getUid());
                })
                .step("undo one", ctx -> view(ctx).edit(() -> {
                    var graph = graph(ctx);
                    var wire = graph.graphModel.getWireModels().stream().filter(VFXEdits::isTrigger).findFirst().orElseThrow();
                    ctx.put("from", wire.getFromPort().getNodeModel().getUid());
                    graph.graphModel.deleteWires(List.of(wire));
                }))
                .ticks(10)
                .frames(5)
                .step("one less", ctx -> equal(ctx, "wires", ctx.<Integer>get("wires") - 1, graph(ctx).graphModel.getWireModels().stream().filter(VFXEdits::isTrigger).count()))
                .drag("join them again", ctx -> {
                    var trigger = (NodeModel) graph(ctx).graphModel.getModel(ctx.get("from"));
                    return view(ctx).getModelElement(trigger.getOutputsById().get(TriggerBlock.EVENT));
                }, ctx -> {
                    var set = (NodeModel) graph(ctx).graphModel.getModel(ctx.get("first"));
                    var at = ElementBounds.of(view(ctx).getModelElement(set.getInputsById().get("flowIn")));
                    return new float[]{at.centerX(), at.centerY()};
                })
                .frames(5)
                .screenshot("joined again")
                .step("as many as before", ctx -> equal(ctx, "wires", ctx.<Integer>get("wires"), graph(ctx).graphModel.getWireModels().stream().filter(VFXEdits::isTrigger).count()));
    }
}
