package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.GraphEditorView;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.node.NodeElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ElementBounds;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import com.lowdragmc.photon.client.vfx.graph.gui.VFXGraphView;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** The graphs Photon brings along, opened: none of their nodes lies on another one. */
@LDLRegisterClient(name = "vfx_arrangement", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxArrangementScenario implements UIScenario {

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.openModularUI("an editor", ctx -> {
                    var view = new GraphEditorView(VFXGraphResource.INSTANCE.getGraphViewFactory());
                    view.layout(layout -> layout.widthPercent(100).heightPercent(100));
                    ctx.put("view", view);
                    return new ModularUI(UI.of(view));
                })
                .awaitScreen(ModularUIScreen.class)
                .awaitModularUI();
        VFXPresets.all().forEach((name, graph) -> s
                .step("open " + name, ctx -> ctx.<GraphEditorView>get("view").loadGraph(graph.get(), tag -> { }))
                .frames(5)
                .screenshot("arrangement_" + name)
                .step("nothing covers anything in " + name, ctx -> {
                    var emitters = VFXOutline.of((VFXGraph) view(ctx).getGraph()).emitters();
                    ctx.check("emitters of " + name, !emitters.isEmpty() && emitters.stream().allMatch(emitter -> view(ctx).getModelElement(emitter.initialize()) != null));
                    apart(ctx, name);
                    ctx.put("places", new ArrayDeque<>(places(ctx)));
                })
                .step("nor on the canvas of a module", ctx -> modules(ctx, name))
                .timeoutMs(60_000));
        s.teardown("close", ctx -> ctx.mc().setScreen(null));
    }

    /** Everything that has nodes of its own. */
    private static List<AbstractNodeModel> places(TestContext ctx) {
        var graph = (VFXGraph) view(ctx).getGraph();
        var outline = VFXOutline.of(graph);
        var places = new ArrayList<AbstractNodeModel>();
        for (var node : graph.graphModel.getNodeModels()) {
            if (node == null) continue;
            if (node instanceof ContextNodeModel context) places.addAll(context.getBlocks());
            places.add(node);
        }
        places.removeIf(node -> outline.nodesOf(node).isEmpty());
        return places;
    }

    /** One after the other, each with a few frames to come up in. */
    private static void modules(TestContext ctx, String name) {
        var places = ctx.<ArrayDeque<AbstractNodeModel>>get("places");
        int turn = (ctx.attempt() - 1) % 4;
        if (turn == 3) {
            var place = places.poll();
            if (place != null) apart(ctx, name + ", " + place.getTitle().getString());
        }
        if (places.isEmpty()) return;
        if (turn == 0) view(ctx).open(places.peek());
        ctx.repeat("the next module");
    }

    private static void apart(TestContext ctx, String name) {
        var cards = new ArrayList<UIElement>();
        for (var element : view(ctx).getLayer(NodeElement.NODE_LAYER).getChildren()) {
            if (element.isDisplayed() && element.getSizeWidth() > 0) cards.add(element);
        }
        ctx.check("something is there: " + name, !cards.isEmpty());
        var over = new ArrayList<String>();
        for (int i = 0; i < cards.size(); i++) {
            for (int j = i + 1; j < cards.size(); j++) {
                ElementBounds a = ElementBounds.of(cards.get(i)), b = ElementBounds.of(cards.get(j));
                if (a.x() < b.right() && b.x() < a.right() && a.y() < b.bottom() && b.y() < a.bottom()) over.add(called(cards.get(i)) + " / " + called(cards.get(j)));
            }
        }
        ctx.check("none on another: " + name, over.isEmpty(), "none", over);
    }

    private static String called(UIElement element) {
        return element instanceof NodeElement node ? node.getModel().getTitle().getString() : element.getClass().getSimpleName();
    }

    private static VFXGraphView view(TestContext ctx) {
        return (VFXGraphView) ctx.<GraphEditorView>get("view").getCurrentView();
    }
}
