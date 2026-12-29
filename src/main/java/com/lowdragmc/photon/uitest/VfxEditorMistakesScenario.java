package com.lowdragmc.photon.uitest;

import static com.lowdragmc.photon.uitest.VfxEditing.equal;

import com.lowdragmc.kilagraph.rendertype.nodes.logic.ExpressionNode;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.graph.GraphLogger;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.GraphEditorView;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.GraphViewPreferences;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ElementBounds;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.block.CustomBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.gui.VFXGraphView;
import com.lowdragmc.photon.client.vfx.graph.operator.SpawnStateNode;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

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
                    float width = ctx.mc().getWindow().getGuiScaledWidth(), height = ctx.mc().getWindow().getGuiScaledHeight();
                    ctx.check("in sight", at.x() > width * 0.03f && at.right() < width * 0.75f && at.y() > height * 0.05f && at.bottom() < height * 0.9f, "clear of the panels", at);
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
                .step("close it", ctx -> ctx.mc().setScreen(null));
        mended(s);
        named(s);
        s.teardown("close it", ctx -> ctx.mc().setScreen(null));
    }

    /** What is known to help is a button away: next to what is selected, and in the list. */
    private static void mended(ScenarioBuilder s) {
        open(s, "too many for the room", ctx -> {
            var graph = new VFXGraph(false);
            var system = graph.system().named("many").capacity(100);
            system.spawn(SpawnBurstBlock.class).input("count", 1234f);
            ctx.put("node", VFXOutline.of(graph).emitters().getFirst().initialize());
            graph.arrange();
            return graph;
        });
        s.step("select it", ctx -> view(ctx).reveal(ctx.<AbstractNodeModel>get("node")))
                .ticks(5)
                .step("it says what is wrong", ctx -> {
                    ctx.check("there", problems(ctx).isDisplayed());
                    equal(ctx, "two things to do", 2, buttons(problems(ctx)).size());
                })
                .screenshot("what to do about it")
                .click("the one that makes room", ctx -> fix(problems(ctx), "vfx.fix.room", 1300), 0)
                .ticks(5)
                .step("there is room", ctx -> {
                    equal(ctx, "for all", 1300, VFXContext.optionOf(ctx.get("node"), InitializeContext.CAPACITY, Integer.class, 0));
                    equal(ctx, "one thing is left", 1, buttons(problems(ctx)).size());
                })
                .screenshot("one of them done")
                .step("back", ctx -> view(ctx).getHistoryStack().undo())
                .ticks(5)
                .step("as it was", ctx -> {
                    var start = view(ctx).getGraph().graphModel.getModel(ctx.<AbstractNodeModel>get("node").getUid());
                    equal(ctx, "the room", 100, VFXContext.optionOf((NodeModel) start, InitializeContext.CAPACITY, Integer.class, 0));
                })
                .step("find the list", ctx -> centre(ctx, FOOTER))
                .clickAt("unfold it", ctx -> ctx.get("at"), 0)
                .frames(5)
                .screenshot("in the list")
                .click("the one that shows them", ctx -> fix(ctx.query().withClass("__node-graph-view_log-list__").one().element(), "vfx.fix.output"), 0)
                .ticks(5)
                .step("they are drawn", ctx -> ctx.check("an output", view(ctx).getGraph().graphModel.getNodeModels().stream()
                        .anyMatch(node -> VFXContext.of(node) instanceof QuadOutputContext)))
                .screenshot("the other one done")
                .step("close it", ctx -> ctx.mc().setScreen(null));
    }

    private static UIElement problems(TestContext ctx) {
        return ctx.query().withClass("__vfx-editor_problems__").one().element();
    }

    private static List<Button> buttons(UIElement list) {
        var found = new ArrayList<Button>();
        for (var child : list.getChildren()) {
            if (child instanceof Button button) found.add(button);
            else found.addAll(buttons(child));
        }
        return found;
    }

    private static UIElement fix(UIElement list, String name, Object... about) {
        var text = Component.translatable(name, about).getString();
        return buttons(list).stream().filter(button -> button.text.getText().getString().equals(text)).findFirst().orElseThrow();
    }

    /** An input of code is a row of its own, which has to wait while the name of it is typed. */
    private static void named(ScenarioBuilder s) {
        open(s, "code of one's own", ctx -> {
            var graph = new VFXGraph(false);
            ctx.put("node", graph.addBlock(new VfxGraphs(graph).burst(1).update, CustomBlock.class));
            graph.arrange();
            return graph;
        });
        s.step("show it", ctx -> {
                    view(ctx).setUnfolded(ctx.get("node"), true);
                    view(ctx).rebuildGraphUI();
                    view(ctx).reveal(ctx.<AbstractNodeModel>get("node"));
                })
                .frames(8)
                .step("a row for its input", ctx -> {
                    ctx.check("strength", VfxEditing.line(card(ctx), "(?i)strength.*"));
                    ctx.check("the title of its code", VfxEditing.line(card(ctx), Pattern.quote(Component.translatable("kg.logic.expression.body").getString())));
                })
                .click("the name of the input", ctx -> name(ctx), 0)
                .key(GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_CONTROL)
                .type("po")
                .ticks(12)
                .step("still typing", ctx -> {
                    ctx.check("into the same", view(ctx).getModularUI().getFocusedElement() == name(ctx));
                    ctx.check("the graph has it", inputs(ctx).contains("po"), "po", inputs(ctx));
                })
                .type("wer")
                .ticks(12)
                .screenshot("typing the name of an input")
                .step("nothing got lost", ctx -> {
                    ctx.check("of the text", name(ctx).getText().equals("power"), "power", name(ctx).getText());
                    ctx.check("the graph has it", inputs(ctx).contains("power"), "power", inputs(ctx));
                })
                .key(GLFW.GLFW_KEY_ENTER)
                .ticks(5)
                .step("the row goes along", ctx -> {
                    ctx.check("power", VfxEditing.line(card(ctx), "power.*"));
                    ctx.check("no strength", !VfxEditing.line(card(ctx), "(?i)strength.*"));
                })
                .screenshot("named");
    }

    private static UIElement card(TestContext ctx) {
        return view(ctx).getModelElement(ctx.<AbstractNodeModel>get("node"));
    }

    private static TextField name(TestContext ctx) {
        return (TextField) VfxEditing.typing(ctx, VfxEditing.setting(ctx, card(ctx), "kg.logic.expression.name"));
    }

    private static Set<String> inputs(TestContext ctx) {
        return ctx.<NodeModel>get("node").getInputsById().keySet();
    }

    private static void open(ScenarioBuilder s, String name, java.util.function.Function<TestContext, VFXGraph> graph) {
        s.openModularUI(name, ctx -> {
                    GraphViewPreferences.put(VFXGraph.class, GraphViewPreferences.Entry.DEFAULTS);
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
