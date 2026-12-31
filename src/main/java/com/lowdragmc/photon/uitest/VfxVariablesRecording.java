package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.gui.GradientColorConfigurator;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.GradientEditor;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.style.StylesheetManager;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.DockSlot;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.PanelLayout;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.blackboard.BlackboardVariableProperty;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIRecording;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.RepeatAroundBlock;
import java.util.List;
import org.lwjgl.glfw.GLFW;

import static com.lowdragmc.photon.uitest.VfxBuildRecording.*;
import static com.lowdragmc.photon.uitest.VfxEditing.*;

/** Two values of the galaxy become variables, which are then changed. For the same window as {@link VfxBuildRecording}. */
@LDLRegisterClient(name = "vfx_variables", group = "photon_tools", registry = UIRecording.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxVariablesRecording implements UIRecording {
    @Override
    public void configure(ScenarioOptions options) {
        options.requiresWorld(true).scenarioTimeoutMs(900_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        String stars = named("Stars", "星星"), colours = named("Colors", "配色"), arms = named("Arms", "旋臂");
        open(s, "galaxy", () -> VfxGalaxy.load("galaxy"), StylesheetManager.ORE_MERGED);
        room(s, 1.5f, 13, 35, 38);
        s.step("the variables beside it", ctx -> {
            var docks = view(ctx).dockManager;
            docks.setLayouts(List.of(new PanelLayout(DockSlot.BOTTOM_RIGHT, 0, 0, PREVIEW, 394, false, List.of(view(ctx).getPreviewTool().getToolId()), 0),
                    new PanelLayout(DockSlot.CENTER, 208, 56, 152, 190, false, List.of(view(ctx).blackboard.getToolId()), 0)));
            docks.getPanel(view(ctx).inspector).setDisplay(false);
            docks.getPanel(view(ctx).blackboard).setDisplay(true);
            view(ctx).graphView.setScale(1);
        });
        place(s, stars, 8, 36);
        s.ticks(170);
        s.take("variables", options -> options.size(3840, 2160).keys(false).noPoster(), t -> {
            t.hold(300);
            mark(t, "expose");
            expose(t, stars, AttributeOverLifeBlock.class, "vfx.port.gradient", colours);
            t.hold(600);
            mark(t, "expose arms");
            expose(t, stars, RepeatAroundBlock.class, "vfx.port.copies", arms);
            t.step("the others know them too", ctx -> view(ctx).edit(() -> {
                for (var other : List.of(named("Nebula", "星云"), named("Comets", "彗星"))) {
                    graph(ctx).read(colours, moduleOf(ctx, other, AttributeOverLifeBlock.class), "gradient");
                    graph(ctx).read(arms, moduleOf(ctx, other, RepeatAroundBlock.class), "copies");
                }
            })).step("keep it", ctx -> VfxGalaxy.keep("variables", graph(ctx)));
            t.hold(900);
            mark(t, "arms");
            t.click("unfold it", ctx -> property(ctx, arms).collapseToggle, 0).frames(8);
            for (var count : new String[]{"3", "5"}) {
                t.click("how many", ctx -> ctx.query().type(TextField.class).visible().where(property(ctx, arms).contentContainer::isAncestorOf).list().getLast().element(), 0).frames(2)
                        .key(GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_CONTROL).type(count).key(GLFW.GLFW_KEY_ENTER).hold(4500);
                mark(t, "arms " + count);
            }
            t.click("unfold it", ctx -> property(ctx, colours).collapseToggle, 0).frames(8)
                    .click("the gradient", ctx -> ctx.query().type(GradientColorConfigurator.class).visible().where(property(ctx, colours)::isAncestorOf).list().getFirst().as(GradientColorConfigurator.class).preview.getChildren().getFirst(), 0).frames(8);
            for (var preset : new String[]{"poison", "fire", "magic"}) {
                t.click("the ones there are", ctx -> ctx.query().type(GradientEditor.class).visible().list().getLast().as(GradientEditor.class).presets, 0).frames(5);
                menu(t, text("ldlib.gui.gradient.preset." + preset));
                t.hold(2200);
                mark(t, preset);
            }
            t.hold(300);
        });
        s.teardown("stop", ctx -> VfxTest.clean());
    }

    private static BlackboardVariableProperty property(TestContext ctx, String name) {
        return (BlackboardVariableProperty) ctx.query().type(BlackboardVariableProperty.class).visible()
                .where(element -> ((BlackboardVariableProperty) element).getModel().getName().equals(name)).list().getFirst().element();
    }

    /** By the circle at the end of its line, and a name for it. */
    private static void expose(ScenarioBuilder t, String emitter, Class<?> type, String port, String name) {
        t.click("its settings", ctx -> inside(rowOf(ctx, emitter, type), BUTTON), 0).frames(8)
                .click("where it comes from", ctx -> inside(setting(ctx, rowOf(ctx, emitter, type), port).lineContainer, SOURCE), 0).frames(8);
        menu(t, text("photon.vfx.editor.source.parameter"), text("photon.vfx.editor.source.new_parameter"));
        t.frames(8).step("what it is called", ctx -> ctx.put("new", graph(ctx).graphModel.getGraphVariableModels().getLast().getName()));
        twice(t, "its name", ctx -> label(ctx, ctx.get("new")));
        t.frames(5).key(GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_CONTROL).type(name).key(GLFW.GLFW_KEY_ENTER).frames(5)
                .check("it has the name", ctx -> graph(ctx).graphModel.getGraphVariableModels().getLast().getName().equals(name))
                .click("its settings again", ctx -> inside(rowOf(ctx, emitter, type), BUTTON), 0).frames(5);
    }

    private static UIElement label(TestContext ctx, String name) {
        return property(ctx, name).label;
    }
}
