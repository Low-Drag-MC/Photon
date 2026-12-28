package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.nodes.logic.ExpressionNode;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.graph.GraphLogger;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.GraphEditorView;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ElementBounds;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.CustomBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.operator.SpawnStateNode;
import com.lowdragmc.photon.client.vfx.graph.gui.VFXGraphView;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import java.util.List;

/** What is wrong with a graph shows on the node and in the list below the canvas, which leads to the node. */
@LDLRegisterClient(name = "vfx_editor_mistakes", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxEditorMistakesScenario implements UIScenario {
    private static final String FOOTER = "__node-graph-view_log-header__", ROW = "__node-graph-view_log-row__";

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true);
    }

    @Override
    public void define(ScenarioBuilder s) {
        open(s, "a graph with a mistake", ctx -> {
            var graph = new VFXGraph(false);
            var system = new VfxGraphs(graph).burst(1);
            graph.arrange();
            // far from the rest, so that being led there shows
            var state = graph.addNode(SpawnStateNode.class, -1500, 900);
            var module = graph.addBlock(system.update, SetAttributeBlock.Size.class);
            graph.connect(state, "time", module, "value");
            ctx.put("module", module);
            ctx.put("node", state);
            return graph;
        });
        s.step("the node is marked", ctx -> {
                    var level = view(ctx).getLoggedLevel(ctx.<AbstractNodeModel>get("node"));
                    ctx.check("as an error", level == GraphLogger.Level.ERROR, GraphLogger.Level.ERROR, level);
                    ctx.check("nothing plays", view(ctx).getPreviewTool().emitter() == null);
                })
                .screenshot("marked")
                .step("find the list", ctx -> centre(ctx, FOOTER))
                .clickAt("unfold it", ctx -> ctx.get("at"), 0)
                .frames(5)
                .step("find the entry", ctx -> centre(ctx, ROW))
                .clickAt("follow it", ctx -> ctx.get("at"), 0)
                .frames(5)
                .screenshot("led to the node")
                .step("that leads to the node", ctx -> {
                    var element = view(ctx).getModelElement(ctx.<AbstractNodeModel>get("node"));
                    ctx.require("it is on the canvas", element != null);
                    var at = ElementBounds.of(element);
                    float width = ctx.mc().getWindow().getGuiScaledWidth();
                    ctx.check("in sight", at.x() > width * 0.15f && at.right() < width * 0.8f, "between the panels", at);
                    ctx.check("where its module is worked on", view(ctx).getPlace() == ctx.get("module"));
                    ctx.check("and selected", view(ctx).isSelected(ctx.<AbstractNodeModel>get("node")));
                })
                .step("mend it", ctx -> {
                    var graph = (VFXGraph) view(ctx).getGraph();
                    graph.graphModel.deleteWires(List.copyOf(graph.graphModel.getWireModels().stream()
                            .filter(wire -> wire.getFromPort().getNodeModel() == ctx.get("node")).toList()));
                    view(ctx).refreshGraphLogger();
                })
                .ticks(20)
                .step("and it plays", ctx -> {
                    ctx.check("no mark", view(ctx).getLoggedLevel(ctx.<AbstractNodeModel>get("node")) == null);
                    ctx.check("in the preview", view(ctx).getPreviewTool().emitter() != null);
                })
                .step("close it", ctx -> ctx.mc().setScreen(null));
        open(s, "code the driver refuses", ctx -> {
            var graph = new VFXGraph(false);
            var system = new VfxGraphs(graph).burst(1);
            var block = graph.addBlock(system.update, CustomBlock.class);
            VFXGraph.setOption(block, CustomBlock.SPEC,
                    ExpressionNode.toJson(new ExpressionNode.ExpressionSpec(List.of(), List.of(), "velocity = nobody;")));
            ctx.put("node", block);
            graph.arrange();
            return graph;
        });
        s.step("its node is marked too", ctx -> {
                    var level = view(ctx).getLoggedLevel(ctx.<AbstractNodeModel>get("node"));
                    ctx.check("as an error", level == GraphLogger.Level.ERROR, GraphLogger.Level.ERROR, level);
                })
                .screenshot("driver")
                .teardown("close it", ctx -> ctx.mc().setScreen(null));
    }

    private static void open(ScenarioBuilder s, String name, java.util.function.Function<TestContext, VFXGraph> graph) {
        s.openModularUI(name, ctx -> {
                    var view = new GraphEditorView(VFXGraphResource.INSTANCE.getGraphViewFactory());
                    view.layout(layout -> layout.widthPercent(100).heightPercent(100));
                    view.loadGraph(graph.apply(ctx), tag -> { });
                    ctx.put("view", view);
                    return new ModularUI(UI.of(view));
                })
                .awaitScreen(ModularUIScreen.class)
                .awaitModularUI()
                .frames(5)
                .step("fit it in", ctx -> view(ctx).fitGraphChildren())
                .ticks(20);
    }

    private static VFXGraphView view(TestContext ctx) {
        return (VFXGraphView) ctx.<GraphEditorView>get("view").getCurrentView();
    }

    private static void centre(TestContext ctx, String style) {
        var element = ctx.query().withClass(style).visible().list().getFirst().element();
        ctx.put("at", new float[]{element.getPositionX() + element.getSizeWidth() / 2, element.getPositionY() + element.getSizeHeight() / 2});
    }
}
