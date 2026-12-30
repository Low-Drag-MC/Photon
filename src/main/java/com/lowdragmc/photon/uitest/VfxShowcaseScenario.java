package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.gui.ui.style.StylesheetManager;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

import static com.lowdragmc.photon.uitest.VfxEditing.*;

/**
 * Large pictures of the graphs Photon brings along, for a film about them: the editor while the effect plays, all emitters,
 * and the module that most is computed for. {@code -Dphoton.vfx.presets=fire:3,rain}, the number being the second to show.
 * {@code -Dldlib2.uitest.window=3840x2160 -Dldlib2.uitest.guiScale=4}. It checks nothing.
 */
@LDLRegisterClient(name = "vfx_showcase", group = "photon_tools", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxShowcaseScenario implements UIScenario {
    /** What is written on a node can be read. */
    private static final float NEAR = 0.75f;

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true).scenarioTimeoutMs(1_800_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        for (var each : System.getProperty("photon.vfx.presets", String.join(",", VFXPresets.all().keySet())).split(",")) {
            var name = each.split(":")[0];
            float second = each.contains(":") ? Float.parseFloat(each.split(":")[1]) : 2;
            open(s, name, StylesheetManager.ORE_MERGED);
            s.step("what it costs says nothing while others use the GPU", ctx -> view(ctx).getPreviewTool().setMeasuring(false));
            s.step("its size", ctx -> ctx.log("%s: %d emitters, %d modules, %d nodes".formatted(name, emitters(ctx).size(), modules(ctx).size(),
                    graph(ctx).graphModel.getNodeModels().stream().filter(Objects::nonNull).count()))).timeoutMs(60_000).waitUntil("it has begun", ctx -> view(ctx).getPreviewTool().seconds() >= second)
                    .step("hold it", ctx -> view(ctx).getPreviewTool().setPaused(true)).ticks(3).screenshot(name + "_editor")
                    .step("only the graph", ctx -> {
                        view(ctx).dockManager.cornerPanels.values().forEach(panel -> panel.setDisplay(false));
                        view(ctx).dockManager.floatingPanels.forEach(panel -> panel.setDisplay(false));
                    }).ticks(2).step("all of it", ctx -> view(ctx).fitGraphChildren()).ticks(3).screenshot(name + "_graph");
            for (int i = 0; i < 2; i++) {
                int rank = i;
                s.step("what is computed most", ctx -> {
                    var places = places(ctx);
                    if (rank < places.size()) view(ctx).open(places.get(rank));
                }).ticks(3).step("all of it", ctx -> view(ctx).fitGraphChildren()).ticks(3).screenshot(name + "_nodes" + i)
                        .step("from near, up to the module", ctx -> {
                            var places = places(ctx);
                            if (rank >= places.size()) return;
                            var canvas = view(ctx).graphView;
                            var module = view(ctx).getModelElement(places.get(rank));
                            canvas.setScale(Math.max(canvas.getScale(), NEAR));
                            canvas.centerOn(module.getPositionX() - canvas.getContentX() + module.getSizeWidth() + 20 - canvas.getContentWidth() / canvas.getScale() / 2,
                                    module.getPositionY() - canvas.getContentY() + canvas.getContentHeight() / canvas.getScale() / 3);
                        }).ticks(3).screenshot(name + "_near" + i);
            }
        }
        s.teardown("close it", ctx -> ctx.mc().setScreen(null));
    }

    private static List<AbstractNodeModel> modules(TestContext ctx) {
        var modules = new ArrayList<AbstractNodeModel>();
        for (var emitter : emitters(ctx)) for (var section : emitter.sections()) modules.addAll(section.getBlocks());
        return modules;
    }

    /** Those that most is computed for come first, one of each name. */
    private static List<AbstractNodeModel> places(TestContext ctx) {
        var outline = VFXOutline.of(graph(ctx));
        var places = modules(ctx);
        places.sort(Comparator.comparingInt((AbstractNodeModel place) -> outline.nodesOf(place).size()).reversed());
        var titles = new HashSet<String>();
        places.removeIf(place -> !titles.add(place.getTitle().getString()));
        return places;
    }
}
