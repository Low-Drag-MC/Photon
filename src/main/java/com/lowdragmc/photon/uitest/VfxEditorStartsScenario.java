package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.gui.ui.elements.ItemLibraryPanel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.graph.EmitterTemplates;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.runtime.VFXPrograms;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

import static com.lowdragmc.photon.uitest.VfxEditing.*;

/** What a new emitter can start as, and what is found under which name. */
@LDLRegisterClient(name = "vfx_editor_starts", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxEditorStartsScenario implements UIScenario {
    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true).scenarioTimeoutMs(150_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        open(s, "uitest_starts", () -> new VFXGraph(false));
        s.step("it says what to do", ctx -> ctx.check("in the middle", !ctx.query().withText(text("photon.vfx.editor.empty")).visible().list().isEmpty()))
                .screenshot("nothing yet");
        choose(s);
        modules(s);
        s.step("close it", ctx -> ctx.mc().setScreen(null)).frames(3);
        for (var id : EmitterTemplates.all().keySet()) {
            s.server("night", sc -> sc.level().setDayTime(14500))
                    .step(id, ctx -> play(ctx, id)).ticks(id.equals("ring") || id.equals("burst") ? 5 : 40)
                    .step(id + " plays", ctx -> ctx.check("has particles", VfxTest.playing().instance().alive() > 0 != id.equals("trail")))
                    .screenshot("template_" + id);
        }
        s.teardown("clean up", ctx -> {
            VfxTest.clean();
            ctx.mc().setScreen(null);
        });
    }

    private static void choose(ScenarioBuilder s) {
        s.click("the tool for emitters", ctx -> last(ctx, text("photon.vfx.editor.add_emitter")), 0).frames(5)
                .screenshot("all of them")
                .step("in words", VfxEditing::translated)
                .type("campfire").frames(5)
                .step("another name for flames", ctx -> equal(ctx, "the first", text("photon.vfx.template.flames"), first(ctx)))
                .screenshot("found")
                .step("tells what is in it", ctx -> {
                    var panel = panel(ctx);
                    ctx.check("about it", !texts(panel.descriptionPanel, text("photon.vfx.template.flames.tip")).isEmpty());
                    ctx.check("its modules", line(panel.descriptionPanel, ".*" + text("vfx_turbulence") + ".*"));
                })
                .key(GLFW.GLFW_KEY_ENTER).frames(5)
                .step("there it is", ctx -> {
                    var added = emitter(ctx, text("photon.vfx.template.flames"));
                    ctx.require("the emitter", added != null);
                    ctx.check("selected", view(ctx).isSelected(added.initialize()));
                    ctx.check("nothing is wrong", view(ctx).getLoggedLevel(added.initialize()) == null);
                    ctx.check("the panel is gone", ctx.query().type(ItemLibraryPanel.class).visible().list().isEmpty());
                })
                .ticks(20)
                .step("and plays", ctx -> {
                    ctx.check("no more need to say what to do", ctx.query().withClass("__vfx-editor_beginning__").list().stream().noneMatch(found -> found.element().isDisplayed()));
                    ctx.check("beside it", view(ctx).getPreviewTool().emitter().instance().alive() > 10);
                    var card = view(ctx).getModelElement(emitter(ctx, text("photon.vfx.template.flames")).initialize());
                    ctx.check("how many there are and what they cost", line(card, "\\d+ / 512 · \\d+\\.\\d\\d ms"));
                })
                .screenshot("numbers")
                .step("too little room", ctx -> VFXGraph.setOption(emitter(ctx, text("photon.vfx.template.flames")).initialize(), InitializeContext.CAPACITY, 20))
                .waitUntil("it says so", ctx -> line(view(ctx).getModelElement(emitter(ctx, text("photon.vfx.template.flames")).initialize()), "20 / 20.*"))
                .screenshot("full");
        click(s, UNDO);
        s.ticks(5).step("room again", ctx -> equal(ctx, "capacity", 512, ((InitializeContext) VFXContext.of(emitter(ctx, text("photon.vfx.template.flames")).initialize())).capacity()));
        s.click("the tool again", ctx -> last(ctx, text("photon.vfx.editor.add_emitter")), 0).frames(5)
                .type("embers fire").frames(5)
                .step("one of a graph in the library", ctx -> ctx.check("the graph and the emitter", first(ctx).equals(text("photon.vfx.preset.fire") + " ▸ embers"), "embers", first(ctx)))
                .key(GLFW.GLFW_KEY_ENTER).frames(5)
                .step("a copy", ctx -> {
                    ctx.require("the emitter", emitter(ctx, "embers") != null);
                    apart(ctx);
                });
        s.click("once more", ctx -> last(ctx, text("photon.vfx.editor.add_emitter")), 0).frames(5)
                .type("nothing like it").frames(3)
                .key(GLFW.GLFW_KEY_ENTER).frames(3)
                .step("nothing comes of that", ctx -> equal(ctx, "emitters", 2, emitters(ctx).size()))
                .key(GLFW.GLFW_KEY_ESCAPE).frames(3);
    }

    /** By the names other programs have for them. */
    private static void modules(ScenarioBuilder s) {
        s.step("the modules of an update", ctx -> view(ctx).itemLibrary.hide())
                .click("the plus of a section", ctx -> plus(view(ctx).getModelElement(emitter(ctx, text("photon.vfx.template.flames")).updates().getFirst())), 0).frames(5);
        for (var name : List.of("curl noise=vfx_turbulence", "sub emitter=vfx_trigger", "shrink=vfx_attribute_over_life", "boids=vfx_flock", "terrain bounce=vfx_collide_blocks", "drag=vfx_drag")) {
            var parts = name.split("=");
            s.step("look for " + parts[0], ctx -> {
                var panel = panel(ctx);
                panel.searchField.setText(parts[0], true);
            }).frames(2).step("found " + parts[0], ctx -> equal(ctx, "the first", text(parts[1]), first(ctx)));
        }
        s.screenshot("a module by another name");
        for (var word : List.of("trail", "strip index")) {
            s.step("look for " + word, ctx -> panel(ctx).searchField.setText(word, true)).frames(2)
                    .step("a trail behind each", ctx -> equal(ctx, "the first", text("photon.vfx.editor.leave_trail"), first(ctx)));
        }
        s.key(GLFW.GLFW_KEY_ENTER).frames(5)
                .step("an emitter of its own", ctx -> {
                    var trail = emitter(ctx, text("photon.vfx.template.trail"));
                    ctx.require("it is there", trail != null);
                    ctx.check("selected", view(ctx).isSelected(trail.initialize()));
                    ctx.check("without a spawner", trail.sources().isEmpty());
                    ctx.check("nothing is wrong", view(ctx).getLoggedLevel(trail.initialize()) == null);
                    apart(ctx);
                }).ticks(30)
                .step("ribbons are drawn", ctx -> ctx.check("points", view(ctx).getPreviewTool().emitter().instance().systems().getLast().alive() > 20, "over 20",
                        view(ctx).getPreviewTool().emitter().instance().systems().getLast().alive()))
                .screenshot("trails behind flames");
    }

    private static ItemLibraryPanel<?> panel(TestContext ctx) {
        var panels = ctx.query().type(ItemLibraryPanel.class).visible().list();
        ctx.require("a panel", !panels.isEmpty());
        return (ItemLibraryPanel<?>) panels.getLast().element();
    }

    private static String first(TestContext ctx) {
        var tree = panel(ctx).searchTree.getRoot();
        ctx.require("something is found", tree != null && !tree.getChildren().isEmpty());
        return tree.getChildren().getFirst().getKey().getDisplayName().getString();
    }

    private static void play(TestContext ctx, String id) {
        VfxTest.stop();
        var path = VfxTest.graph("template_" + id, graph -> EmitterTemplates.all().get(id).accept(graph.system()));
        var problems = VFXPrograms.get(path).program().problems();
        ctx.check(id + " builds", problems.isEmpty(), List.of(), problems);
        var player = ctx.requirePlayer();
        var look = player.getLookAngle();
        VfxTest.play(ctx, BlockPos.containing(player.position().add(new Vec3(look.x, 0, look.z).normalize().scale(5)).add(0, 0.5, 0)), VfxTest.emitter(path));
    }
}
