package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.GraphEditorView;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import org.joml.Vector4f;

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
                .step("fit in " + name, ctx -> ctx.<GraphEditorView>get("view").getCurrentView().fitGraphChildren())
                .frames(5)
                .screenshot("arrangement_" + name)
                .step("nothing covers anything in " + name, ctx -> apart(ctx, name)));
        s.teardown("close", ctx -> ctx.mc().setScreen(null));
    }

    private static void apart(TestContext ctx, String name) {
        var view = ctx.<GraphEditorView>get("view").getCurrentView();
        var places = new LinkedHashMap<AbstractNodeModel, Vector4f>();
        for (var node : view.getGraph().graphModel.getNodeModels()) {
            var place = view.contentRectOf(node);
            if (place != null && place.z > 0) places.put(node, place);
        }
        ctx.check("nodes of " + name, !places.isEmpty());
        var over = new ArrayList<String>();
        var nodes = new ArrayList<>(places.keySet());
        for (int i = 0; i < nodes.size(); i++) {
            var a = places.get(nodes.get(i));
            ctx.log("SIZE %s: %.0f x %.0f".formatted(nodes.get(i).getTitle().getString(), a.z, a.w));
            for (int j = i + 1; j < nodes.size(); j++) {
                var b = places.get(nodes.get(j));
                if (a.x < b.x + b.z && b.x < a.x + a.z && a.y < b.y + b.w && b.y < a.y + a.w) {
                    over.add(nodes.get(i).getTitle().getString() + " / " + nodes.get(j).getTitle().getString());
                }
            }
        }
        ctx.check("none on another in " + name, over.isEmpty(), "none", over);
    }
}
