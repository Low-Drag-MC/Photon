package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.nodes.channel.SplitNode;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Menu;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.style.StylesheetManager;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.BlockNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ElementBounds;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.lowdraglib2.uitest.input.Keys;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import java.util.List;
import org.lwjgl.glfw.GLFW;

import static com.lowdragmc.photon.uitest.VfxEditing.*;

/** What is done all the time takes one click or one key, and what comes of it is in sight. */
@LDLRegisterClient(name = "vfx_editor_quick", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxEditorQuickScenario implements UIScenario {
    private static final String VALUE = "__vfx-editor_value__";
    private static final int LIFETIME = 0, SIZE = 1;

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true).scenarioTimeoutMs(120_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        VfxEditing.open(s, "quick", VfxEditorQuickScenario::made, StylesheetManager.ORE_MERGED);
        s.step("nothing is in the way", ctx -> {
            ctx.check("no variables, so their panel is folded", folded(ctx));
            free(ctx, "flames");
            free(ctx, "sparks");
        });

        s.click("a value on the card", ctx -> inside(row(ctx, LIFETIME), VALUE), 0).ticks(3)
                .step("its field is there, all of it selected", ctx -> {
                    ctx.check("unfolded", view(ctx).isUnfolded(module(ctx, LIFETIME)));
                    var field = ctx.requireUI().getFocusedElement();
                    ctx.require("a field has the keyboard", field instanceof TextField);
                    ctx.check("that of this module", row(ctx, LIFETIME).isAncestorOf(field));
                    equal(ctx, "selected", ((TextField) field).getRawText().length(), ctx.<Integer>getField(field, "selectionEnd"));
                })
                .screenshot("a click on a value")
                .type("3").key(Keys.ENTER).ticks(5)
                .step("typing replaced it", ctx -> equal(ctx, "lifetime", 3f, value(module(ctx, LIFETIME), "value")))
                .click("the same value", ctx -> inside(row(ctx, LIFETIME), VALUE), 0).ticks(3)
                .check("folded again", ctx -> !view(ctx).isUnfolded(module(ctx, LIFETIME)));

        s.step("far away from it", ctx -> {
                    select(ctx, List.of(emitter(ctx, "sparks").initialize()));
                    view(ctx).graphView.setScale(0.3f);
                })
                .hover("the canvas", ctx -> view(ctx).canvas)
                .key(GLFW.GLFW_KEY_F).ticks(5)
                .step("F brings it", ctx -> {
                    ctx.check("large", view(ctx).graphView.getScale() > 0.5f, "> 0.5", view(ctx).graphView.getScale());
                    free(ctx, "sparks");
                })
                .screenshot("F");

        s.step("the size, which comes from a node", ctx -> {
                    select(ctx, List.of(module(ctx, SIZE)));
                    view(ctx).reveal(module(ctx, SIZE));
                })
                .ticks(5)
                .click("where it comes from", ctx -> inside(configurator(ctx, "vfx.attribute.size"), SOURCE), 0).frames(5)
                .screenshot("the other outputs of a node")
                .click("another output of that node", VfxEditorQuickScenario::green, 0).ticks(5)
                .step("it has that one now", ctx -> ctx.check("green", source(ctx) == ((NodeModel) source(ctx).getNodeModel()).getOutputsById().get("g")));

        s.step("the lifetime, where the folded variables are", ctx -> {
                    select(ctx, List.of(module(ctx, LIFETIME)));
                    var canvas = view(ctx).graphView;
                    var card = view(ctx).getModelElement(emitter(ctx, "flames").initialize());
                    canvas.centerOn(card.getPositionX() - canvas.getContentX() - 4 + canvas.getContentWidth() / 2 / canvas.getScale(),
                            card.getPositionY() - canvas.getContentY() - 20 + canvas.getContentHeight() / 2 / canvas.getScale());
                }).ticks(3)
                .click("where it comes from", ctx -> inside(configurator(ctx, "vfx.attribute.lifetime"), SOURCE), 0).frames(5);
        menu(s, text("photon.vfx.editor.source.parameter"), text("photon.vfx.editor.source.new_parameter"));
        s.ticks(5)
                .step("a variable one can tell apart", ctx -> {
                    var variables = graph(ctx).graphModel.getGraphVariableModels();
                    equal(ctx, "variables", 1, variables.size());
                    ctx.check("named after the emitter", variables.getFirst().getName().startsWith("flames "), "flames ...", variables.getFirst().getName());
                    ctx.check("in sight", !folded(ctx));
                    free(ctx, "flames");
                })
                .screenshot("a new variable");
        s.teardown("close it", ctx -> ctx.mc().setScreen(null));
    }

    private static VFXGraph made() {
        var graph = new VFXGraph(false);
        for (var name : List.of("flames", "sparks")) {
            var system = graph.system().named(name).capacity(256);
            system.spawn(SpawnRateBlock.class).input("rate", 50f);
            system.start(SetAttributeBlock.Lifetime.class).input("value", 1f);
            var size = system.start(SetAttributeBlock.Size.class);
            var split = graph.addNode(SplitNode.class, 0, 0);
            graph.connect(split, "r", size.model(), "value");
            system.output(QuadOutputContext.class);
        }
        graph.arrange();
        return graph;
    }

    private static BlockNodeModel module(TestContext ctx, int index) {
        return emitter(ctx, "flames").initialize().getBlocks().get(index);
    }

    private static UIElement row(TestContext ctx, int index) {
        return view(ctx).getModelElement(module(ctx, index));
    }

    private static PortModel source(TestContext ctx) {
        return VFXOutline.sourceOf(module(ctx, SIZE).getInputsById().get("value"));
    }

    private static UIElement green(TestContext ctx) {
        var name = " · " + ((NodeModel) source(ctx).getNodeModel()).getOutputsById().get("g").getDisplayName().getString();
        var found = ctx.query().type(TextElement.class).visible().where(element -> ((TextElement) element).getText().getString().endsWith(name)
                && element.getFirstAncestorOfType(Menu.class) != null).list();
        ctx.require("the menu has it", !found.isEmpty());
        return found.getFirst().element();
    }

    private static boolean folded(TestContext ctx) {
        var panel = view(ctx).dockManager.getPanel(view(ctx).blackboard);
        return panel != null && panel.isCollapsed();
    }

    /** That no panel lies on the card of {@code emitter}. */
    private static void free(TestContext ctx, String emitter) {
        var card = ElementBounds.of(view(ctx).getModelElement(emitter(ctx, emitter).initialize()));
        for (var tool : List.of(view(ctx).inspector, view(ctx).getPreviewTool(), view(ctx).blackboard)) {
            var panel = view(ctx).dockManager.getPanel(tool);
            if (panel == null || !panel.isDisplayed()) continue;
            var at = ElementBounds.of(panel);
            ctx.check(emitter + " is beside " + tool.getToolId(), at.right() <= card.x() + 1 || card.right() <= at.x() + 1 || at.bottom() <= card.y() + 1 || card.bottom() <= at.y() + 1, at, card);
        }
    }
}
