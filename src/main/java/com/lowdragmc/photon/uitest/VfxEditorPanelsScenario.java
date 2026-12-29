package com.lowdragmc.photon.uitest;

import static com.lowdragmc.photon.uitest.VfxEditing.*;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.DockSlot;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.GraphPanel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.GraphViewPreferences;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.IGraphTool;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ElementBounds;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import java.util.List;
import java.util.function.Function;

/** The panels stay where somebody puts them: behind another tab, in a smaller window and the next time as well. */
@LDLRegisterClient(name = "vfx_editor_panels", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxEditorPanelsScenario implements UIScenario {
    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").scenarioTimeoutMs(120_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        open(s, "fire");
        s.step("as the editor has them", ctx -> {
                    ctx.check("nobody has moved them", !view(ctx).arePanelsArranged());
                    ctx.check("nothing to remember", GraphViewPreferences.get(VFXGraph.class).panels().isEmpty());
                    ctx.put("first", view(ctx).dockManager.getLayouts());
                })
                .drag("the settings into the middle", ctx -> of(ctx, view(ctx).inspector).title,
                        ctx -> new float[]{ElementBounds.of(view(ctx)).centerX(), ElementBounds.of(view(ctx)).centerY() - 60}).frames(5);
        larger(s);
        s.step("it floats", ctx -> {
                    ctx.check("floating", of(ctx, view(ctx).inspector).getSlot() == DockSlot.CENTER);
                    ctx.put("place", ElementBounds.of(of(ctx, view(ctx).inspector)));
                    ctx.check("kept", GraphViewPreferences.get(VFXGraph.class).panels().size() == view(ctx).dockManager.getLayouts().size());
                })
                .screenshot("floating")
                .step("another tab", ctx -> ctx.<UIElement>get("view").setDisplay(false)).ticks(5)
                .step("and back", ctx -> ctx.<UIElement>get("view").setDisplay(true)).ticks(5)
                .step("still there", ctx -> same(ctx, view(ctx).inspector))
                .step("a small window", ctx -> size(ctx, 45)).ticks(5)
                .step("inside", ctx -> {
                    var panel = ElementBounds.of(of(ctx, view(ctx).inspector));
                    var room = ElementBounds.of(view(ctx).canvas);
                    ctx.check("all of it", panel.right() <= room.right() + 1 && panel.bottom() <= room.bottom() + 1 && panel.y() >= room.y() - 1, room, panel);
                })
                .screenshot("small")
                .step("a large one", ctx -> size(ctx, 100)).ticks(5)
                .step("where it was", ctx -> same(ctx, view(ctx).inspector))
                .drag("the preview to the variables", ctx -> of(ctx, view(ctx).getPreviewTool()).title,
                        ctx -> new float[]{ElementBounds.of(view(ctx).canvas).x() + 8, ElementBounds.of(view(ctx).canvas).y() + 8}).ticks(3)
                .step("in one panel", ctx -> {
                    ctx.check("the same", of(ctx, view(ctx).getPreviewTool()) == of(ctx, view(ctx).blackboard));
                    ctx.check("two tabs", of(ctx, view(ctx).blackboard).tabView.tabHeaderContainer.isDisplayed());
                })
                .click("its tab", ctx -> of(ctx, view(ctx).getPreviewTool()).getToolTabs().get(view(ctx).getPreviewTool()), 0).ticks(3)
                .click("fold the settings", ctx -> of(ctx, view(ctx).inspector).collapseToggle, 0).ticks(3)
                .step("the settings are folded", ctx -> ctx.check("folded", of(ctx, view(ctx).inspector).isCollapsed()))
                .screenshot("rearranged")
                .step("as it is on disk", ctx -> {
                    ctx.put("left", view(ctx).dockManager.getLayouts());
                    GraphViewPreferences.setFile(GraphViewPreferences.getFile());
                });
        again(s, "fire");
        s.step("the next time", ctx -> {
                    equal(ctx, "all of them", ctx.<List<?>>get("left"), view(ctx).dockManager.getLayouts());
                    ctx.check("the tab too", of(ctx, view(ctx).getPreviewTool()).getSelectedTool() == view(ctx).getPreviewTool());
                    ctx.check("folded", of(ctx, view(ctx).inspector).isCollapsed());
                    ctx.check("shown", view(ctx).getPreviewTool().isDisplayed());
                })
                .screenshot("the next time")
                .click("unfold them", ctx -> of(ctx, view(ctx).inspector).collapseToggle, 0).ticks(3)
                .step("as large as before", ctx -> same(ctx, view(ctx).inspector))
                .step("the particles", ctx -> view(ctx).showTable(true)).ticks(3)
                .drag("into the settings", ctx -> of(ctx, view(ctx).getParticleTable()).title,
                        ctx -> new float[]{ElementBounds.of(view(ctx).canvas).right() - 8, ElementBounds.of(view(ctx).canvas).y() + 8}).ticks(3)
                .step("not shown", ctx -> view(ctx).showTable(false)).ticks(3)
                .step("its panel neither", ctx -> ctx.check("hidden", !of(ctx, view(ctx).getParticleTable()).isDisplayed()))
                .step("shown again", ctx -> view(ctx).showTable(true)).ticks(3)
                .step("its panel too", ctx -> ctx.check("shown", of(ctx, view(ctx).getParticleTable()).isDisplayed()))
                .clickAt("the canvas", ctx -> new float[]{ElementBounds.of(view(ctx).canvas).centerX() + 150, ElementBounds.of(view(ctx).canvas).bottom() - 30}, 1).frames(5);
        menu(s, text("graph.reset_panels"));
        s.step("as at first", ctx -> {
                    ctx.check("nobody has moved them", !view(ctx).arePanelsArranged());
                    var now = view(ctx).dockManager.getLayouts();
                    ctx.check("all of them", ctx.<List<?>>get("first").containsAll(now) && now.size() == ctx.<List<?>>get("first").size(), ctx.get("first"), now);
                    ctx.check("nothing to remember", GraphViewPreferences.get(VFXGraph.class).panels().isEmpty());
                })
                .ticks(3)
                .screenshot("reset")
                .teardown("clean up", ctx -> {
                    GraphViewPreferences.put(VFXGraph.class, GraphViewPreferences.Entry.DEFAULTS);
                    ctx.mc().setScreen(null);
                });
    }

    /** By its lower edge. */
    private static void larger(ScenarioBuilder s) {
        s.step("find the edge", ctx -> {
                    var at = ElementBounds.of(of(ctx, view(ctx).inspector));
                    ctx.put("edge", new float[]{at.centerX(), at.bottom() - 0.5f});
                })
                .hoverAt("the edge", ctx -> ctx.get("edge"))
                .step("take it", ctx -> ctx.input().mouseDown(ctx.<float[]>get("edge")[0], ctx.<float[]>get("edge")[1], 0));
        for (int i = 1; i <= 4; i++) {
            int by = i * 8;
            s.step("pull " + i, ctx -> ctx.input().dragTo(ctx.<float[]>get("edge")[0], ctx.<float[]>get("edge")[1] + by, 0));
        }
        s.step("let go", ctx -> ctx.input().mouseUp(ctx.<float[]>get("edge")[0], ctx.<float[]>get("edge")[1] + 32, 0)).ticks(3);
    }

    private static GraphPanel of(TestContext ctx, IGraphTool tool) {
        return view(ctx).dockManager.getPanel(tool);
    }

    private static void size(TestContext ctx, float percent) {
        ctx.<UIElement>get("view").layout(layout -> layout.widthPercent(percent).heightPercent(percent));
    }

    private static void same(TestContext ctx, IGraphTool tool) {
        ElementBounds before = ctx.get("place"), now = ElementBounds.of(of(ctx, tool));
        ctx.check("the same place", Math.abs(before.x() - now.x()) + Math.abs(before.y() - now.y())
                + Math.abs(before.right() - now.right()) + Math.abs(before.bottom() - now.bottom()) < 3, before, now);
    }
}
