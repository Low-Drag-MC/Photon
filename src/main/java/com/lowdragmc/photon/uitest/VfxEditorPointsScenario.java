package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.GraphEditorView;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.data.points.PointsValue;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.gui.VFXGraphView;
import com.lowdragmc.photon.client.vfx.graph.operator.PointOfCloudNode;

/** A point cloud is chosen on the node that uses it, and says what is wrong with a file. */
@LDLRegisterClient(name = "vfx_editor_points", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxEditorPointsScenario implements UIScenario {
    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.openModularUI("a graph with a point cloud", ctx -> {
                    var graph = new VFXGraph(false);
                    var system = new VfxGraphs(graph).rate(200).start(SetAttributeBlock.Lifetime.class, 1f).start(SetAttributeBlock.Size.class, 0.02f);
                    var point = graph.addNode(PointOfCloudNode.class, 0, 0);
                    graph.connect(point, "position", graph.addBlock(system.initialize, SetAttributeBlock.Position.class), "value");
                    graph.connect(point, "color", graph.addBlock(system.initialize, SetAttributeBlock.Color.class), "value");
                    ctx.put("point", point);
                    graph.arrange();
                    var view = new GraphEditorView(VFXGraphResource.INSTANCE.getGraphViewFactory());
                    view.layout(layout -> layout.widthPercent(100).heightPercent(100));
                    view.loadGraph(graph, tag -> ctx.put("saved", tag));
                    ctx.put("view", view);
                    return new ModularUI(UI.of(view));
                })
                .awaitScreen(ModularUIScreen.class)
                .awaitModularUI()
                .frames(5)
                .step("fit it in", ctx -> view(ctx).fitGraphChildren())
                .ticks(20)
                .screenshot("as made")
                .step("show the points", ctx -> view(ctx).reveal(ctx.<AbstractNodeModel>get("point")))
                .waitUntil("it says how many there are", ctx -> says(ctx, "48,000 points"))
                .screenshot("points")
                .step("a file that is none", ctx -> type(ctx, "photon:points/azaleas.ply", "photon:models/sphere.obj"))
                .waitUntil("it says why it is no use", ctx -> says(ctx, "This is not a .ply file"))
                .screenshot("not a point cloud")
                .step("another one", ctx -> type(ctx, "photon:models/sphere.obj", "photon:points/old_tree.ply"))
                .waitUntil("it says how many there are", ctx -> says(ctx, "31,619 points"))
                .ticks(20)
                .screenshot("another point cloud")
                .step("the graph has it", ctx -> {
                    var uid = ctx.<NodeModel>get("point").getUid();
                    var value = ((NodeModel) view(ctx).getGraph().graphModel.getModel(uid)).getInputsById().get("cloud").getEmbeddedValue().getValue();
                    ctx.check("the tree", value instanceof PointsValue points && points.source().getFile().getPath().equals("points/old_tree.ply"), "old_tree.ply", value);
                    var emitter = view(ctx).getPreviewTool().emitter();
                    int alive = emitter == null || emitter.instance() == null ? -1 : emitter.instance().alive();
                    ctx.check("and plays", alive > 20, "> 20", alive);
                })
                .teardown("close it", ctx -> ctx.mc().setScreen(null));
    }

    private static boolean says(TestContext ctx, String text) {
        return ctx.query().type(Label.class).list().stream().anyMatch(label -> ((Label) label.element()).getText().getString().equals(text));
    }

    private static void type(TestContext ctx, String is, String to) {
        var fields = ctx.query().type(TextField.class).where(field -> ((TextField) field).getText().equals(is)).list();
        ctx.require("a field for the file", !fields.isEmpty());
        ((TextField) fields.getFirst().element()).setText(to);
    }

    private static VFXGraphView view(TestContext ctx) {
        return (VFXGraphView) ctx.<GraphEditorView>get("view").getCurrentView();
    }
}
