package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.gui.ui.elements.TextElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.itemlibrary.ItemLibrary;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.Model;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.ModelState;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.graph.VFXEdits;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import java.util.List;
import java.util.Set;
import org.lwjgl.glfw.GLFW;

import static com.lowdragmc.photon.uitest.VfxEditing.*;

/** The emitters of a graph as cards: what can be done to them with the mouse. */
@LDLRegisterClient(name = "vfx_overview", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxOverviewScenario implements UIScenario {
    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true).scenarioTimeoutMs(120_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        open(s, "guardian");
        s.screenshot("guardian");
        shown(s);
        values(s);
        rows(s);
        cards(s);
        several(s);
        s.teardown("close it", ctx -> ctx.mc().setScreen(null));
    }

    private static void shown(ScenarioBuilder s) {
        s.step("a card for every emitter, a row for every module", ctx -> {
            for (var emitter : emitters(ctx)) {
                ctx.check(emitter.name(), view(ctx).getModelElement(emitter.initialize()) != null);
                for (var section : emitter.sections()) {
                    ctx.check("its " + section.getTitle().getString(), view(ctx).getModelElement(section) != null);
                    for (var block : section.getBlocks()) ctx.check("and its " + block.getTitle().getString(), view(ctx).getModelElement(block) != null);
                }
            }
            var outline = VFXOutline.of(graph(ctx));
            long stray = graph(ctx).graphModel.getNodeModels().stream().filter(node -> node != null && outline.placeOf(node) != node)
                    .filter(node -> view(ctx).getModelElement(node) != null).count();
            ctx.check("no node among them", stray == 0, 0, stray);
            int alive = view(ctx).getPreviewTool().emitter().instance().alive();
            ctx.check("it plays", alive > 1000, "> 1000", alive);
            ctx.put("player", view(ctx).getPreviewTool().emitter());
        });
    }

    private static void values(ScenarioBuilder s) {
        s.click("a module", ctx -> row(ctx, "dust", "Gusts"), 0)
                .frames(3)
                .step("it is what is shown beside them", ctx -> {
                    ctx.check("selected", view(ctx).isSelected(module(ctx, "dust", "Gusts")));
                    ctx.check("with its label", "Gusts".equals(field(ctx, "photon.vfx.editor.name").getText()));
                })
                .screenshot("a module")
                .click("its frequency", ctx -> field(ctx, "vfx.port.frequency"), 0)
                .key(GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_CONTROL)
                .type("1.5")
                .key(GLFW.GLFW_KEY_ENTER)
                .frames(3)
                .step("is in the graph", ctx -> equal(ctx, "frequency", 1.5f, value(module(ctx, "dust", "Gusts"), "frequency")));
        click(s, UNDO);
        s.step("and out of it", ctx -> equal(ctx, "frequency", 0.55f, value(module(ctx, "dust", "Gusts"), "frequency")));
        click(s, REDO);
        s.step("and back", ctx -> equal(ctx, "frequency", 1.5f, value(module(ctx, "dust", "Gusts"), "frequency")));
        click(s, UNDO);
        s.click("the label", ctx -> field(ctx, "photon.vfx.editor.name"), 0)
                .key(GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_CONTROL)
                .type("Squalls")
                .key(GLFW.GLFW_KEY_ENTER)
                .frames(3)
                .step("is on the card", ctx -> ctx.check("in the row", !texts(row(ctx, "dust", "Squalls"), "Squalls").isEmpty()));
        click(s, UNDO);
        s.step("and off it", ctx -> ctx.check("the old one", module(ctx, "dust", "Gusts") != null));
    }

    private static void rows(ScenarioBuilder s) {
        s.click("the eye of a module", ctx -> inside(row(ctx, "dust", "Gusts"), EYE), 0)
                .frames(3)
                .screenshot("switched off")
                .step("switches it off", ctx -> equal(ctx, "state", ModelState.DISABLED, module(ctx, "dust", "Gusts").getState()));
        click(s, UNDO);
        s.step("until it is undone", ctx -> ctx.check("on", module(ctx, "dust", "Gusts").getState() != ModelState.DISABLED));

        s.drag("a module up", ctx -> row(ctx, "dust", "Homeward"), ctx -> above(row(ctx, "dust", "Whirl")))
                .frames(3)
                .step("is there", ctx -> equal(ctx, "order", List.of("Homeward", "Whirl", "Gusts"), names(section(ctx, "dust", "Whirl")).subList(0, 3)));
        click(s, UNDO);
        s.step("and not any more", ctx -> equal(ctx, "order", List.of("Whirl", "Gusts", "Homeward"), names(section(ctx, "dust", "Whirl")).subList(0, 3)))
                .drag("a module to another emitter", ctx -> row(ctx, "dust", "Gusts"),
                        ctx -> above(view(ctx).getModelElement(emitter(ctx, "wave").updates().getFirst().getBlocks().getFirst())))
                .frames(3)
                .screenshot("in another emitter")
                .step("is there now", ctx -> {
                    equal(ctx, "first of the other", "Gusts", names(emitter(ctx, "wave").updates().getFirst()).getFirst());
                    ctx.check("selected", view(ctx).isSelected(module(ctx, "wave", "Gusts")));
                    ctx.check("fed as before", VFXOutline.sourceOf(module(ctx, "wave", "Gusts").getInputsById().get("strength")) != null);
                });
        click(s, UNDO);
        s.step("and back again", ctx -> equal(ctx, "order", List.of("Whirl", "Gusts", "Homeward"), names(section(ctx, "dust", "Whirl")).subList(0, 3)))
                .drag("a module to where it cannot be", ctx -> row(ctx, "dust", "Gusts"),
                        ctx -> above(view(ctx).getModelElement(emitter(ctx, "wave").sources().getFirst().getBlocks().getFirst())))
                .frames(3)
                .step("stays", ctx -> equal(ctx, "order", List.of("Whirl", "Gusts", "Homeward"), names(section(ctx, "dust", "Whirl")).subList(0, 3)))

                .click("pick one", ctx -> row(ctx, "dust", "Homeward"), 0)
                .key(GLFW.GLFW_KEY_C, GLFW.GLFW_MOD_CONTROL)
                .click("and another", ctx -> row(ctx, "dust", "Whirl"), 0)
                .key(GLFW.GLFW_KEY_V, GLFW.GLFW_MOD_CONTROL)
                .frames(3)
                .step("a copy is behind it", ctx -> equal(ctx, "order", List.of("Whirl", "Homeward", "Gusts", "Homeward"), names(section(ctx, "dust", "Whirl")).subList(0, 4)))
                .key(GLFW.GLFW_KEY_DELETE)
                .frames(3)
                .step("and gone", ctx -> equal(ctx, "order", List.of("Whirl", "Gusts", "Homeward"), names(section(ctx, "dust", "Whirl")).subList(0, 3)));

        s.step("count the modules", ctx -> ctx.put("modules", section(ctx, "dust", "Whirl").getBlockCount()))
                .click("the plus of a section", ctx -> plus(view(ctx).getModelElement(section(ctx, "dust", "Whirl"))), 0)
                .frames(5)
                .screenshot("the library")
                .step("offers what fits", ctx -> ctx.check("gravity", !ctx.query().withText(text("vfx_gravity")).visible().list().isEmpty()));
        s.type("Drag").frames(5);
        twice(s, "choose one", ctx -> ctx.query().type(TextElement.class).withText(text("vfx_drag")).visible()
                .where(element -> element.getFirstAncestorOfType(ItemLibrary.class) != null).list().getLast().element());
        s.frames(5)
                .step("it is at the end", ctx -> {
                    var section = section(ctx, "dust", "Whirl");
                    equal(ctx, "one more", ctx.<Integer>get("modules") + 1, section.getBlockCount());
                    ctx.check("selected", view(ctx).isSelected(section.getBlocks().getLast()));
                });
        click(s, UNDO);
    }

    private static void cards(ScenarioBuilder s) {
        s.click("add an emitter", ctx -> last(ctx, text("photon.vfx.editor.add_emitter")), 0)
                .frames(5);
        menu(s, text("photon.vfx.preset.fire"), "flames");
        s.step("it has a name of its own", ctx -> {
                    equal(ctx, "emitters", 6, emitters(ctx).size());
                    ctx.check("flames 2", emitter(ctx, "flames 2") != null);
                    ctx.check("selected", view(ctx).isSelected(emitter(ctx, "flames 2").initialize()));
                })
                .screenshot("another emitter")
                .step("and does not cover another", VfxEditing::apart)
                .key(GLFW.GLFW_KEY_D, GLFW.GLFW_MOD_CONTROL)
                .frames(3)
                .step("neither does a copy of it", ctx -> {
                    equal(ctx, "emitters", 7, emitters(ctx).size());
                    ctx.check("flames 3", emitter(ctx, "flames 3") != null);
                    apart(ctx);
                })
                .key(GLFW.GLFW_KEY_DELETE)
                .frames(3)
                .step("which is gone again", ctx -> equal(ctx, "emitters", 6, emitters(ctx).size()));
        click(s, UNDO);
        click(s, UNDO);
        click(s, UNDO);
        s.step("as there were", ctx -> equal(ctx, "emitters", 5, emitters(ctx).size()))
                .click("the plus of a card", ctx -> plus(view(ctx).getModelElement(emitter(ctx, "wave").initialize())), 0)
                .frames(5);
        menu(s, text("vfx_output_mesh"));
        s.step("has another output", ctx -> equal(ctx, "outputs", 2, emitter(ctx, "wave").outputs().size()))
                .key(GLFW.GLFW_KEY_DELETE)
                .frames(3)
                .step("and one less", ctx -> equal(ctx, "outputs", 1, emitter(ctx, "wave").outputs().size()))
                .step("so far it plays as it did", ctx -> ctx.log("playing " + view(ctx).getPreviewTool().emitter()))
                .clickAt("what an emitter offers", ctx -> title(ctx, "flames"), 1)
                .frames(5);
        menu(s, text("photon.vfx.editor.alone"));
        s.ticks(20)
                .step("only that one plays", ctx -> {
                    var systems = view(ctx).getPreviewTool().emitter().instance();
                    ctx.check("few particles", systems.alive() < 10_000, "< 10000", systems.alive());
                })
                .screenshot("alone")
                .clickAt("once more", ctx -> title(ctx, "flames"), 1)
                .frames(5);
        menu(s, text("photon.vfx.editor.alone"));
        s.ticks(30)
                .step("all of them", ctx -> ctx.check("the dust too", view(ctx).getPreviewTool().emitter().instance().alive() > 100_000));
    }

    private static void several(ScenarioBuilder s) {
        s.step("cut modules of two sections", ctx -> {
                    var dust = emitter(ctx, "dust");
                    var chosen = List.of(dust.initialize().getBlocks().getLast(), module(ctx, "dust", "Whirl"));
                    ctx.put("blocks", List.of(dust.initialize().getBlockCount(), dust.updates().getFirst().getBlockCount()));
                    select(ctx, chosen);
                    view(ctx).cutSelectedElements();
                })
                .frames(3)
                .step("both are gone", ctx -> {
                    equal(ctx, "of the first", ctx.<List<Integer>>get("blocks").getFirst() - 1, emitter(ctx, "dust").initialize().getBlockCount());
                    equal(ctx, "of the second", ctx.<List<Integer>>get("blocks").getLast() - 1, emitter(ctx, "dust").updates().getFirst().getBlockCount());
                    select(ctx, List.of(emitter(ctx, "dust").updates().getFirst()));
                    view(ctx).pasteElementsAt(null);
                })
                .frames(3)
                .step("and come back where they are put", ctx -> {
                    equal(ctx, "in the second", ctx.<List<Integer>>get("blocks").getLast() + 1, emitter(ctx, "dust").updates().getFirst().getBlockCount());
                    ctx.check("with its name", module(ctx, "dust", "Whirl") != null);
                    select(ctx, List.of(emitter(ctx, "dust").initialize().getBlocks().getFirst(), module(ctx, "dust", "Whirl")));
                    view(ctx).duplicateSelectedElements();
                })
                .frames(3)
                .step("copies stay in their sections", ctx -> {
                    equal(ctx, "in the first", ctx.<List<Integer>>get("blocks").getFirst(), emitter(ctx, "dust").initialize().getBlockCount());
                    equal(ctx, "in the second", ctx.<List<Integer>>get("blocks").getLast() + 2, emitter(ctx, "dust").updates().getFirst().getBlockCount());
                });
        for (int i = 0; i < 3; i++) click(s, UNDO);
        s.step("cut everything", ctx -> {
                    ctx.put("nodes", VFXOutline.of(graph(ctx)).users().size());
                    view(ctx).selectAllElements();
                    view(ctx).cutSelectedElements();
                })
                .frames(3)
                .step("the emitters are gone", ctx -> {
                    equal(ctx, "emitters", 0, emitters(ctx).size());
                    view(ctx).pasteElementsAt(null);
                })
                .frames(3)
                .step("and all come back", ctx -> {
                    equal(ctx, "emitters", 5, emitters(ctx).size());
                    equal(ctx, "what they are computed from", ctx.get("nodes"), VFXOutline.of(graph(ctx)).users().size());
                });
        for (int i = 0; i < 2; i++) click(s, UNDO);
        s.step("open a module", ctx -> view(ctx).open(module(ctx, "dust", "Homeward")))
                .ticks(5)
                .step("cut what is on its canvas", ctx -> {
                    ctx.put("own", VFXOutline.of(graph(ctx)).nodesOf(module(ctx, "dust", "Homeward")).size());
                    view(ctx).selectAllElements();
                    view(ctx).cutSelectedElements();
                })
                .frames(3)
                .step("only the module stays", ctx -> {
                    equal(ctx, "nodes", 0, VFXOutline.of(graph(ctx)).nodesOf(module(ctx, "dust", "Homeward")).size());
                    view(ctx).pasteElementsAt(null);
                })
                .frames(3)
                .step("the nodes come back", ctx -> {
                    var nodes = graph(ctx).graphModel.getNodeModels().stream().filter(node -> node != null && !(node instanceof ContextNodeModel) && view(ctx).getModelElement(node) != null
                            && VFXOutline.of(graph(ctx)).users().getOrDefault(node, Set.of()).isEmpty()).count();
                    ctx.check("as many", nodes >= ctx.<Integer>get("own"), ctx.get("own"), nodes);
                });
        for (int i = 0; i < 2; i++) click(s, UNDO);
        s.step("still on the same canvas", ctx -> {
                    ctx.check("the module", view(ctx).getPlace() == module(ctx, "dust", "Homeward"));
                    equal(ctx, "with all of its nodes", ctx.get("own"), VFXOutline.of(graph(ctx)).nodesOf(module(ctx, "dust", "Homeward")).size());
                    view(ctx).edit(() -> new VFXEdits(graph(ctx)).remove(List.of(module(ctx, "dust", "Homeward"))));
                })
                .frames(3)
                .step("a module that goes takes its canvas along", ctx -> ctx.check("back at the emitters", view(ctx).getPlace() == null));
        click(s, UNDO);
        s.step("it is there again", ctx -> {
                    ctx.check("the module", module(ctx, "dust", "Homeward") != null);
                    view(ctx).close();
                })
                .frames(3);
        typedAndGone(s);
    }

    /** A value still being typed counts, whatever is done next. */
    private static void typedAndGone(ScenarioBuilder s) {
        s.click("a module", ctx -> row(ctx, "dust", "Gusts"), 0)
                .frames(3)
                .click("its frequency", ctx -> field(ctx, "vfx.port.frequency"), 0)
                .key(GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_CONTROL)
                .type("2.5")
                .step("open another at once", ctx -> view(ctx).open(module(ctx, "dust", "Homeward")))
                .frames(3)
                .step("it was taken", ctx -> {
                    equal(ctx, "frequency", 2.5f, value(module(ctx, "dust", "Gusts"), "frequency"));
                    view(ctx).close();
                })
                .frames(3);
        click(s, UNDO);
        s.step("one step back", ctx -> equal(ctx, "frequency", 0.55f, value(module(ctx, "dust", "Gusts"), "frequency")));
    }

    private static void select(TestContext ctx, List<? extends Model> models) {
        view(ctx).batchSelection(() -> {
            view(ctx).clearAllSelected();
            models.forEach(view(ctx)::addSelected);
        });
    }
}
