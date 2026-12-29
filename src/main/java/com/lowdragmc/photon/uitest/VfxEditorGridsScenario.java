package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.gui.ui.elements.Menu;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.itemlibrary.ItemLibrary;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ElementBounds;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.SurfaceOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import java.util.List;
import org.lwjgl.glfw.GLFW;

import static com.lowdragmc.photon.uitest.VfxEditing.emitter;
import static com.lowdragmc.photon.uitest.VfxEditing.last;
import static com.lowdragmc.photon.uitest.VfxEditing.line;
import static com.lowdragmc.photon.uitest.VfxEditing.menu;
import static com.lowdragmc.photon.uitest.VfxEditing.plus;
import static com.lowdragmc.photon.uitest.VfxEditing.select;
import static com.lowdragmc.photon.uitest.VfxEditing.text;
import static com.lowdragmc.photon.uitest.VfxEditing.texts;
import static com.lowdragmc.photon.uitest.VfxEditing.translated;
import static com.lowdragmc.photon.uitest.VfxEditing.twice;
import static com.lowdragmc.photon.uitest.VfxEditing.view;

@LDLRegisterClient(name = "vfx_editor_grids", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxEditorGridsScenario implements UIScenario {
    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true);
    }

    @Override
    public void define(ScenarioBuilder s) {
        VfxEditing.open(s, "pond");
        s.step("select what makes it a grid", ctx -> select(ctx, List.of(emitter(ctx, "water").initialize())))
                .frames(10)
                .screenshot("pond")
                .step("its cells on the card, its settings beside", ctx -> {
                    ctx.check("on the card", line(view(ctx).getModelElement(emitter(ctx, "water").initialize()), "192×1×192.*"));
                    VfxEditing.configurator(ctx, "vfx.port.cellsX");
                    translated(ctx);
                });
        s.click("the tool for emitters", ctx -> last(ctx, text("photon.vfx.editor.add_emitter")), 0).frames(5);
        twice(s, "a grid", ctx -> last(ctx, text("photon.vfx.editor.grid_emitter")));
        s.frames(5).step("a new one", ctx -> {
            var grid = emitter(ctx, text("photon.vfx.editor.grid_emitter"));
            ctx.require("is there", grid != null);
            ctx.check("of cells", grid.isGrid());
            ctx.check("with a sheet", VFXContext.of(grid.outputs().getFirst()) instanceof SurfaceOutputContext);
            ctx.check("nothing is wrong with it", view(ctx).getLoggedLevel(grid.initialize()) == null);
            float right = ElementBounds.of(view(ctx).getModelElement(grid.initialize())).right();
            ctx.check("in sight", right < ctx.mc().getWindow().getGuiScaledWidth() * 0.8f, "left of the panels", right);
        });
        s.click("add to it", ctx -> plus(view(ctx).getModelElement(emitter(ctx, text("photon.vfx.editor.grid_emitter")).initialize())), 0).frames(5)
                .step("nothing to spawn it with", ctx -> {
                    var menu = ctx.query().type(TextElement.class).visible().where(element -> element.getFirstAncestorOfType(Menu.class) != null).list().stream()
                            .map(found -> ((TextElement) found.element()).getText().getString()).toList();
                    ctx.check("an update", menu.contains(text("vfx_stage")), text("vfx_stage"), menu);
                    ctx.check("no spawner", !menu.contains(text("vfx_spawn")), "without " + text("vfx_spawn"), menu);
                })
                .screenshot("sections")
                .clickAt("beside it", ctx -> new float[]{ctx.mc().getWindow().getGuiScaledWidth() * 0.6f, ctx.mc().getWindow().getGuiScaledHeight() * 0.9f}, 0)
                .frames(3);
        modules(s, text("photon.vfx.editor.grid_emitter"), true);
        modules(s, "stones", false);
        s.step("make one of the loose ones a grid", ctx -> VFXGraph.setOption(emitter(ctx, "stones").initialize(), InitializeContext.ARRANGED, InitializeContext.GRID))
                .ticks(10)
                .step("its spawner says that it is idle", ctx -> {
                    var spawn = view(ctx).getModelElement(emitter(ctx, "stones").sources().getFirst());
                    ctx.check("so", !texts(spawn, text("photon.vfx.editor.grid_spawn")).isEmpty());
                })
                .screenshot("an idle spawner")
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0))
                .teardown("close it", ctx -> ctx.mc().setScreen(null));
    }

    private static boolean offers(TestContext ctx, String module) {
        return !ctx.query().type(TextElement.class).withText(text(module)).visible().where(element -> element.getFirstAncestorOfType(ItemLibrary.class) != null).list().isEmpty();
    }

    private static void modules(ScenarioBuilder s, String emitter, boolean grid) {
        s.click("a module for " + emitter, ctx -> plus(view(ctx).getModelElement(emitter(ctx, emitter).updates().getFirst())), 0).frames(5)
                .type("Grid")
                .frames(5)
                .step("something to leave in a grid from " + emitter, ctx -> {
                    ctx.check("is there", offers(ctx, "vfx_add_to_grid"));
                    translated(ctx);
                })
                .screenshot("modules_" + emitter)
                .key(GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_CONTROL)
                .type("Waves")
                .frames(5)
                .step("waves for " + emitter, ctx -> ctx.check(grid ? "are there" : "are not", offers(ctx, "vfx_waves") == grid))
                .key(GLFW.GLFW_KEY_ESCAPE)
                .frames(3);
    }
}
