package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.GraphPanel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.GraphViewPreferences;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.Model;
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
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpeedBlock;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import java.util.function.Supplier;
import org.lwjgl.glfw.GLFW;

import static com.lowdragmc.photon.uitest.VfxEditing.*;

/** What is worked on is not behind anything, and what does nothing looks like it. */
@LDLRegisterClient(name = "vfx_editor_room", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxEditorRoomScenario implements UIScenario {
    private static final int MODULES = 40;

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").scenarioTimeoutMs(120_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        variables(s);
        switchedOff(s);
        below(s);
        said(s);
        s.teardown("clean up", ctx -> {
            GraphViewPreferences.put(VFXGraph.class, GraphViewPreferences.Entry.DEFAULTS);
            ctx.mc().setScreen(null);
        });
    }

    private static void variables(ScenarioBuilder s) {
        open(s, "with variables", () -> VFXPresets.all().values().stream().map(Supplier::get).filter(graph -> !graph.graphModel.getGraphVariableModels().isEmpty()
                && VFXOutline.of(graph).emitters().size() < 3).findFirst().orElseThrow());
        s.step("room for the variables", ctx -> {
                    ctx.check("open", !variables(ctx).isCollapsed());
                    free(ctx);
                })
                .step("a narrow window", ctx -> wide(ctx, 60)).ticks(10)
                .step("no room for them", ctx -> ctx.check("folded", variables(ctx).isCollapsed()))
                .screenshot("narrow")
                .step("a wide one", ctx -> wide(ctx, 100)).ticks(10)
                .step("there is again", ctx -> {
                    ctx.check("open", !variables(ctx).isCollapsed());
                    ctx.check("nobody has moved the panels", !view(ctx).arePanelsArranged());
                    free(ctx);
                })
                .screenshot("wide")
                .click("someone folds them", ctx -> variables(ctx).collapseToggle, 0).ticks(5)
                .step("all of it is brought into view", ctx -> view(ctx).fitGraphChildren()).ticks(3)
                .click("and unfolds them", ctx -> variables(ctx).collapseToggle, 0).ticks(5)
                .step("there is room again", ctx -> {
                    ctx.check("open", !variables(ctx).isCollapsed());
                    free(ctx);
                })
                .step("the panels as they were", ctx -> view(ctx).resetPanels()).ticks(5)
                .step("a graph without any", ctx -> view(ctx).loadGraph(new VFXGraph())).ticks(10)
                .step("nothing to show", ctx -> ctx.check("folded", variables(ctx).isCollapsed()))
                .click("someone wants them", ctx -> variables(ctx).collapseToggle, 0).ticks(5)
                .step("another graph", ctx -> view(ctx).loadGraph(VFXPresets.all().get("fire").get())).ticks(10)
                .step("as they were left", ctx -> {
                    ctx.check("open", !variables(ctx).isCollapsed());
                    ctx.check("someone has moved the panels", view(ctx).arePanelsArranged());
                });
    }

    private static void switchedOff(ScenarioBuilder s) {
        open(s, "fire");
        s.step("all are in use", ctx -> {
                    for (var emitter : emitters(ctx)) ctx.check(emitter.name() + ": lines that are dim", dim(ctx, emitter) == 0, 0, dim(ctx, emitter));
                })
                .click("switch one off", ctx -> inside(view(ctx).getModelElement(emitters(ctx).getFirst().initialize()), EYE), 0).ticks(5)
                .step("all of it is dim", ctx -> {
                    var off = emitters(ctx).getFirst();
                    int lines = off.sections().stream().mapToInt(section -> 1 + section.getBlockCount()).sum();
                    ctx.check("its lines", dim(ctx, off) == lines && lines > 6, lines, dim(ctx, off));
                    for (var other : emitters(ctx).subList(1, emitters(ctx).size())) equal(ctx, other.name(), 0, dim(ctx, other));
                })
                .screenshot("one is off");
    }

    /** Where a new module and a new section end up that are added to a card taller than the canvas, above the bar with the problems. */
    private static void below(ScenarioBuilder s) {
        open(s, "tall", () -> {
            var graph = new VFXGraph(false);
            var system = graph.system().named("tall").capacity(10);
            system.spawn(SpawnRateBlock.class).input("rate", 500f);
            for (int i = 0; i < MODULES; i++) system.update(GravityBlock.class);
            system.output(QuadOutputContext.class);
            return graph;
        });
        s.step("there is something to warn of", ctx -> ctx.check("the bar", bar(ctx, "__node-graph-view_log-footer__").isDisplayed()))
                .click("add to the long section", ctx -> plus(view(ctx).getModelElement(emitter(ctx, "tall").updates().getFirst())), 0).frames(5)
                .type(text("vfx_drag")).frames(5)
                .key(GLFW.GLFW_KEY_ENTER).ticks(10)
                .step("the new one is in sight", ctx -> {
                    var added = emitter(ctx, "tall").updates().getFirst().getBlocks().getLast();
                    ctx.check("the module", VFXGraph.nodeOf(added) instanceof DragBlock);
                    aboveBars(ctx, added);
                })
                .screenshot("below")
                .step("back to where the card starts", ctx -> view(ctx).fitGraphChildren()).ticks(3)
                .click("add to the emitter", ctx -> plus(view(ctx).getModelElement(emitter(ctx, "tall").initialize())), 0).frames(5);
        menu(s, text("vfx_output_light"));
        s.ticks(10)
                .step("the new section is in sight", ctx -> {
                    var added = emitter(ctx, "tall").sections().getLast();
                    ctx.check("the section", VFXContext.of(added) instanceof LightOutputContext);
                    aboveBars(ctx, added);
                })
                .screenshot("a section below");
    }

    private static void aboveBars(TestContext ctx, Model added) {
        var line = ElementBounds.of(view(ctx).getModelElement(added));
        var room = ElementBounds.of(view(ctx).canvas);
        float bottom = Math.min(ElementBounds.of(bar(ctx, "__node-graph-view_log-footer__")).y(), ElementBounds.of(bar(ctx, "__vfx-editor_hint__")).y());
        ctx.check("above the bars", line.y() > room.y() && line.bottom() <= bottom, "over " + bottom, line);
        free(ctx, line);
    }

    /** What the cards and the bar below them say. */
    private static void said(ScenarioBuilder s) {
        open(s, "two emitters", () -> {
            var graph = new VFXGraph(false);
            var fine = graph.system().named("fine").capacity(100);
            fine.spawn(SpawnRateBlock.class).input("rate", 1f);
            fine.start(SpeedBlock.class).input("min", 0.4f).input("max", 2.6f);
            fine.start(SpeedBlock.class).input("min", 3f).input("max", 3f);
            fine.output(QuadOutputContext.class);
            var many = graph.system().named("many").capacity(10);
            many.spawn(SpawnRateBlock.class).input("rate", 500f);
            many.output(QuadOutputContext.class);
            return graph;
        });
        s.step("how fast they are", ctx -> {
                    var speeds = emitter(ctx, "fine").initialize().getBlocks();
                    ctx.check("between two speeds", line(view(ctx).getModelElement(speeds.get(0)), ".* 0\\.4 ~ 2\\.6"));
                    ctx.check("always the same", line(view(ctx).getModelElement(speeds.get(1)), ".* 3"));
                })
                .step("whose problem it is", ctx -> ctx.check("the emitter", line(bar(ctx, "__node-graph-view_log-summary__").getParent(), "many · .*")))
                .click("all there is to say", ctx -> bar(ctx, "__node-graph-view_log-header__"), 0).frames(5)
                .step("one line and what is above it", ctx -> {
                    float height = bar(ctx, "__node-graph-view_log-footer__").getSizeHeight();
                    ctx.check("no higher than that takes", height < 50, "< 50", height);
                    var row = ElementBounds.of(bar(ctx, "__node-graph-view_log-row__"));
                    var list = ElementBounds.of(bar(ctx, "__node-graph-view_log-list__"));
                    ctx.check("all of the line", row.y() >= list.y() - 0.5f && row.bottom() <= list.bottom() + 0.5f, list, row);
                    ctx.check("said once", line(bar(ctx, "__node-graph-view_log-row__"), "many · .*") && !line(bar(ctx, "__node-graph-view_log-header__"), "many · .*"));
                })
                .screenshot("the log");
    }

    private static UIElement bar(TestContext ctx, String type) {
        return ctx.query().withClass(type).list().getFirst().element();
    }

    private static int dim(TestContext ctx, VFXOutline.Emitter emitter) {
        return view(ctx).getModelElement(emitter.initialize()).selfAndAllChildren().filter(line -> line.hasClass("__vfx-editor_off__")).toList().size();
    }

    private static GraphPanel variables(TestContext ctx) {
        return view(ctx).dockManager.getPanel(view(ctx).blackboard);
    }

    private static void wide(TestContext ctx, float percent) {
        ctx.<UIElement>get("view").layout(layout -> layout.widthPercent(percent));
    }

    /** The cards that start in the canvas do not start behind a panel. */
    private static void free(TestContext ctx) {
        free(ctx, ElementBounds.of(view(ctx).getModelElement(emitters(ctx).getFirst().initialize())));
    }

    private static void free(TestContext ctx, ElementBounds what) {
        for (var panel : view(ctx).dockManager.cornerPanels.values()) {
            if (!panel.isDisplayed() || panel.isCollapsed()) continue;
            var at = ElementBounds.of(panel);
            boolean over = what.x() < at.right() - 1 && at.x() < what.right() - 1 && what.y() < at.bottom() - 1 && at.y() < what.bottom() - 1;
            ctx.check("not behind " + panel.title.getText().getString(), !over, "apart from " + at, what);
        }
    }
}
