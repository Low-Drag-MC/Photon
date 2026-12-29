package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.GraphEditorView;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.itemlibrary.ItemLibrary;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.Model;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.BlockNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.compiler.VFXCompiler;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.group.GroupBlock;
import com.lowdragmc.photon.client.vfx.graph.group.GroupEdits;
import com.lowdragmc.photon.client.vfx.graph.group.GroupInputNode;
import com.lowdragmc.photon.client.vfx.graph.group.VFXGroups.Group;
import com.lowdragmc.photon.client.vfx.graph.group.VFXGroups;
import com.lowdragmc.photon.client.vfx.graph.operator.AgeNode;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import java.util.ArrayList;
import java.util.List;
import org.lwjgl.glfw.GLFW;

import static com.lowdragmc.photon.uitest.VfxEditing.*;

/** Module groups in the editor: made, used, changed, entered and saved with the mouse. */
@LDLRegisterClient(name = "vfx_editor_groups", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxEditorGroupsScenario implements UIScenario {
    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true).scenarioTimeoutMs(120_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        open(s, "fire");
        packed(s);
        inputs(s);
        used(s);
        wired(s);
        library(s);
        published(s);
        unpacked(s);
        s.teardown("close it", ctx -> {
            IResourcePath saved = ctx.get("saved");
            if (saved != null) VFXGraphResource.INSTANCE.getResourceInstance().listWritableProviders().getFirst().removeResource(saved);
            ctx.mc().setScreen(null);
        });
    }

    private static void packed(ScenarioBuilder s) {
        s.step("choose two modules", ctx -> select(ctx, update(ctx, "flames").getBlocks()))
                .click("right-click one", ctx -> element(ctx, update(ctx, "flames").getBlocks().getFirst()), 1)
                .frames(5);
        menu(s, text("photon.vfx.editor.pack"));
        s.step("they are a group now", ctx -> {
                    equal(ctx, "one module", 1, update(ctx, "flames").getBlockCount());
                    equal(ctx, "of a group", 2, group(ctx, "group 1").getBlockCount());
                    ctx.check("with a card", element(ctx, group(ctx, "group 1")) != null);
                    ctx.check("and its rows", group(ctx, "group 1").getBlocks().stream().allMatch(block -> element(ctx, block) != null));
                    ctx.check("selected, to be given a name", view(ctx).isSelected(group(ctx, "group 1")));
                    ctx.check("called what it is", !texts(element(ctx, use(ctx, "flames")), "group 1").isEmpty());
                })
                .ticks(15)
                .screenshot("packed")
                .step("and play as before", ctx -> plays(ctx));
        click(s, UNDO);
        s.step("until it is undone", ctx -> {
            equal(ctx, "modules", 2, update(ctx, "flames").getBlockCount());
            equal(ctx, "groups", 0, groups(ctx).size());
        });
        click(s, REDO);
        s.step("and done again", ctx -> {
                    equal(ctx, "groups", 1, groups(ctx).size());
                    view(ctx).reveal(group(ctx, "group 1"));
                })
                .frames(5)
                .click("its title", ctx -> inside(element(ctx, group(ctx, "group 1")), "__vfx-editor_title__"), 0)
                .frames(3)
                .click("its name", ctx -> field(ctx, "vfx.port.name"), 0)
                .key(GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_CONTROL)
                .type("Rising heat")
                .key(GLFW.GLFW_KEY_ENTER)
                .ticks(12)
                .step("is what those that use it are called", ctx -> {
                    ctx.check("the card", group(ctx, "Rising heat") != null);
                    ctx.check("the module", !texts(element(ctx, use(ctx, "flames")), "Rising heat").isEmpty());
                });
    }

    private static void inputs(ScenarioBuilder s) {
        s.step("show the values of a module", ctx -> {
                    view(ctx).setUnfolded(turbulence(ctx), true);
                    view(ctx).rebuildGraphUI();
                    view(ctx).reveal(turbulence(ctx));
                })
                .frames(8)
                .click("where one is from", ctx -> inside(setting(ctx, element(ctx, turbulence(ctx)), "vfx.port.strength"), SOURCE), 0)
                .frames(5);
        menu(s, text("photon.vfx.editor.source.group"), text("photon.vfx.editor.source.new_group_input"));
        s.step("the group asks for it", ctx -> {
                    ctx.check("a row for it", element(ctx, input(ctx)) != null);
                    equal(ctx, "with what it was as the default", 1.2f, value(input(ctx), GroupInputNode.DEFAULT));
                    equal(ctx, "which is what is given", 1.2f, value(use(ctx, "flames"), text("vfx.port.strength")));
                    view(ctx).setUnfolded(turbulence(ctx), false);
                    view(ctx).setUnfolded(use(ctx, "flames"), true);
                    view(ctx).setUnfolded(input(ctx), true);
                    view(ctx).rebuildGraphUI();
                })
                .frames(8)
                .screenshot("an input")
                .step("go to who uses it", ctx -> view(ctx).reveal(use(ctx, "flames")))
                .frames(5)
                .click("what is given", ctx -> typing(ctx, setting(ctx, element(ctx, use(ctx, "flames")), "vfx.port.strength")), 0)
                .key(GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_CONTROL)
                .type("5")
                .key(GLFW.GLFW_KEY_ENTER)
                .ticks(12)
                .step("is in the graph", ctx -> {
                    equal(ctx, "here", 5f, value(use(ctx, "flames"), text("vfx.port.strength")));
                    equal(ctx, "not for others", 1.2f, value(input(ctx), GroupInputNode.DEFAULT));
                    plays(ctx);
                    view(ctx).reveal(input(ctx));
                })
                .frames(5)
                .click("the name of the input", ctx -> typing(ctx, setting(ctx, element(ctx, input(ctx)), "vfx.port.name")), 0)
                .key(GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_CONTROL)
                .type("gusts")
                .ticks(12)
                .step("nothing moves while it is typed", ctx -> ctx.check("still typing", view(ctx).getModularUI().getFocusedElement() instanceof TextField))
                .type(" now")
                .key(GLFW.GLFW_KEY_ENTER)
                .ticks(12)
                .step("those that use it go along", ctx -> {
                    ctx.log(use(ctx, "flames").getInputsById().keySet().toString());
                    equal(ctx, "with what they gave", 5f, value(use(ctx, "flames"), "gusts now"));
                    plays(ctx);
                });
        // typed in two goes, but without leaving the field
        click(s, UNDO);
        s.step("and back", ctx -> equal(ctx, "with what they gave", 5f, value(use(ctx, "flames"), text("vfx.port.strength"))));
        click(s, REDO);
        s.step("and there again", ctx -> {
                    equal(ctx, "with what they gave", 5f, value(use(ctx, "flames"), "gusts now"));
                    view(ctx).reveal(input(ctx));
                })
                .frames(5)
                .click("the name once more", ctx -> typing(ctx, setting(ctx, element(ctx, input(ctx)), "vfx.port.name")), 0)
                .key(GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_CONTROL)
                .key(GLFW.GLFW_KEY_DELETE)
                .ticks(12)
                .type("breeze")
                .key(GLFW.GLFW_KEY_ENTER)
                .ticks(12)
                .step("not lost by having no name for a while", ctx -> equal(ctx, "with what they gave", 5f, value(use(ctx, "flames"), "breeze")))
                .click("the name for the last time", ctx -> typing(ctx, setting(ctx, element(ctx, input(ctx)), "vfx.port.name")), 0)
                .key(GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_CONTROL)
                .type("gusts now")
                .key(GLFW.GLFW_KEY_ENTER)
                .ticks(12)
                .step("as before", ctx -> equal(ctx, "with what they gave", 5f, value(use(ctx, "flames"), "gusts now")));
    }

    private static void used(ScenarioBuilder s) {
        s.step("go to the group", ctx -> view(ctx).reveal(group(ctx, "Rising heat")))
                .frames(5)
                .click("the plus of the group", ctx -> button(element(ctx, group(ctx, "Rising heat")), 2), 0)
                .frames(5)
                .step("offers what goes with the rest", ctx -> {
                    ctx.check("gravity", offered(ctx, "vfx_gravity"));
                    ctx.check("no rate of births", !offered(ctx, "vfx_spawn_rate"));
                    ctx.check("nor itself", !offered(ctx, "Rising heat"));
                    ctx.check("but another", offered(ctx, "vfx.group.swirl"));
                    ctx.check("that fits", !offered(ctx, "vfx.group.flicker"));
                })
                .screenshot("what goes into a group")
                .key(GLFW.GLFW_KEY_ESCAPE)
                .frames(3)
                .step("close it", ctx -> {
                    view(ctx).itemLibrary.hide();
                    view(ctx).reveal(update(ctx, "smoke"));
                })
                .frames(5)
                .click("the plus of an update", ctx -> button(element(ctx, update(ctx, "smoke")), 1), 0)
                .frames(5)
                .step("offers the group", ctx -> ctx.check("there", offered(ctx, "Rising heat")));
        s.type("heat").frames(5);
        twice(s, "choose it", ctx -> ctx.query().type(TextElement.class).withText("Rising heat").visible()
                .where(element -> view(ctx).itemLibrary.searchTree.isAncestorOf(element)).list().getFirst().element());
        s.ticks(15)
                .step("it is used twice", ctx -> {
                    equal(ctx, "with the default", 1.2f, value(use(ctx, "smoke"), "gusts now"));
                    equal(ctx, "apart from the other", 5f, value(use(ctx, "flames"), "gusts now"));
                    plays(ctx);
                });
    }

    /** Typed into while something is wired to the same input elsewhere. */
    private static void wired(ScenarioBuilder s) {
        s.step("compute it for one", ctx -> {
                    view(ctx).edit(() -> {
                        var age = graph(ctx).addNode(AgeNode.class, 0, 0);
                        graph(ctx).connect(age, "share", use(ctx, "smoke"), "gusts now");
                    });
                    view(ctx).setUnfolded(input(ctx), true);
                    view(ctx).rebuildGraphUI();
                    view(ctx).reveal(input(ctx));
                })
                .ticks(10)
                .click("the name of the input", ctx -> typing(ctx, setting(ctx, element(ctx, input(ctx)), "vfx.port.name")), 0)
                .key(GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_CONTROL)
                .type("gale")
                .ticks(12)
                .step("the text is still there", ctx -> {
                    ctx.check("being typed", view(ctx).getModularUI().getFocusedElement() instanceof TextField field && field.getText().equals("gale"));
                    ctx.check("the wire waits", use(ctx, "smoke").getInputsById().get("gusts now").isConnected());
                    view(ctx).getModularUI().clearFocus();
                })
                .ticks(12)
                .step("and moves afterwards", ctx -> {
                    ctx.check("to the new name", VFXOutline.sourceOf(use(ctx, "smoke").getInputsById().get("gale")) != null);
                    equal(ctx, "for the other as well", 5f, value(use(ctx, "flames"), "gale"));
                    plays(ctx);
                });
        click(s, UNDO);
        click(s, UNDO);
        s.step("in one step", ctx -> {
            equal(ctx, "the old name", 5f, value(use(ctx, "flames"), "gusts now"));
            ctx.check("and no wire", !use(ctx, "smoke").getInputsById().get("gusts now").isConnected());
        });
    }

    private static void library(ScenarioBuilder s) {
        s.step("use one that comes with Photon", ctx -> {
                    var swirl = VFXGroups.library().values().stream().flatMap(List::stream).filter(group -> group.name().equals("swirl")).findFirst().orElseThrow();
                    view(ctx).edit(() -> new GroupEdits(graph(ctx)).use(swirl, update(ctx, "embers"), -1));
                })
                .ticks(15)
                .step("it plays", ctx -> {
                    ctx.check("under its name", !texts(element(ctx, use(ctx, "embers")), text("vfx.group.swirl")).isEmpty());
                    plays(ctx);
                    view(ctx).reveal(use(ctx, "embers"));
                })
                .frames(5);
        twice(s, "go there", ctx -> element(ctx, use(ctx, "embers")));
        s.ticks(5)
                .screenshot("another graph")
                .step("shows the graph it is in", ctx -> {
                    ctx.check("that one", group(ctx, "swirl") != null && update(ctx, "embers") == null);
                    ctx.check("not to be changed", view(ctx).isReadOnly());
                    ctx.check("with its card selected", view(ctx).isSelected(group(ctx, "swirl")));
                    ctx.<GraphEditorView>get("view").popToLevel(0);
                })
                .ticks(5)
                .step("and back", ctx -> {
                    ctx.check("to be changed", !view(ctx).isReadOnly());
                    select(ctx, List.of(use(ctx, "embers")));
                })
                .click("right-click it", ctx -> element(ctx, use(ctx, "embers")), 1)
                .frames(5);
        menu(s, text("photon.vfx.editor.bring"));
        s.ticks(15)
                .step("it is here now", ctx -> {
                    ctx.check("with a card", element(ctx, group(ctx, "swirl")) != null);
                    ctx.check("which is used", VFXGroups.of(use(ctx, "embers")).path() == null);
                    plays(ctx);
                })
                .screenshot("brought here");
        click(s, UNDO);
        s.step("or not", ctx -> {
            ctx.check("no card", group(ctx, "swirl") == null);
            ctx.check("but the library", VFXGroups.of(use(ctx, "embers")).path() != null);
        });
    }

    private static void published(ScenarioBuilder s) {
        s.step("show the group", ctx -> view(ctx).reveal(group(ctx, "Rising heat")))
                .frames(5)
                .click("right-click the group", ctx -> inside(element(ctx, group(ctx, "Rising heat")), "__vfx-editor_title__"), 1)
                .frames(5)
                .step("where it can go", ctx -> ctx.check("there is somewhere", !VFXGraphResource.INSTANCE.getResourceInstance().listWritableProviders().isEmpty()))
                .hover("save it", ctx -> entry(ctx, text("photon.vfx.editor.publish")))
                .frames(5)
                .click("to the first", ctx -> entry(ctx, VFXGraphResource.INSTANCE.getResourceInstance().listWritableProviders().getFirst().getDisplayName().getString()), 0)
                .ticks(15)
                .step("it is used from there", ctx -> {
                    ctx.check("no card", group(ctx, "Rising heat") == null);
                    var saved = VFXGroups.of(use(ctx, "flames"));
                    ctx.require("the library has it", saved != null && saved.path() != null);
                    ctx.put("saved", saved.path());
                    ctx.check("by both", saved.path().equals(VFXGroups.of(use(ctx, "smoke")).path()));
                    equal(ctx, "with what they give", 5f, value(use(ctx, "flames"), "gusts now"));
                    plays(ctx);
                    view(ctx).reveal(use(ctx, "flames"));
                })
                .frames(5);
        twice(s, "go there", ctx -> element(ctx, use(ctx, "flames")));
        s.ticks(5)
                .step("change it", ctx -> {
                    ctx.check("allowed", !view(ctx).isReadOnly());
                    view(ctx).edit(() -> VFXGraph.setOption(VFXGroups.in(null, graph(ctx)).getFirst().inputNodes().getFirst(), GroupInputNode.NAME, "wind"));
                    ctx.<GraphEditorView>get("view").notifySaved();
                    ctx.<GraphEditorView>get("view").popToLevel(0);
                })
                .ticks(15)
                .step("those that use it have changed", ctx -> {
                    equal(ctx, "with what they gave", 5f, value(use(ctx, "flames"), "wind"));
                    plays(ctx);
                });
        click(s, UNDO);
        click(s, UNDO);
        s.ticks(10)
                .step("it can be had back", ctx -> {
                    ctx.check("with its card", group(ctx, "Rising heat") != null);
                    plays(ctx);
                });
        click(s, REDO);
        s.ticks(5);
    }

    private static void unpacked(ScenarioBuilder s) {
        s.step("choose it", ctx -> {
                    ctx.put("had", update(ctx, "flames").getBlockCount());
                    view(ctx).setUnfolded(use(ctx, "flames"), false);
                    view(ctx).rebuildGraphUI();
                    view(ctx).reveal(use(ctx, "flames"));
                })
                .frames(5)
                .click("right-click it", ctx -> element(ctx, use(ctx, "flames")), 1)
                .frames(5);
        menu(s, text("photon.vfx.editor.unpack"));
        s.ticks(15)
                .screenshot("unpacked")
                .step("its modules are in its place", ctx -> {
                    equal(ctx, "one more", ctx.<Integer>get("had") + 1, update(ctx, "flames").getBlockCount());
                    ctx.check("without the group", use(ctx, "flames") == null);
                    ctx.check("with what it was given", update(ctx, "flames").getBlocks().stream().anyMatch(block -> block.getInputsById().containsKey("strength")
                            && Float.valueOf(5).equals(value(block, "strength"))));
                    plays(ctx);
                });
    }

    // ---- eyes ----------------------------------------------------------------------------------

    private static void plays(TestContext ctx) {
        var systems = view(ctx).getPreviewTool().emitter().instance();
        ctx.check("it plays", systems.alive() > 10, "> 10", systems.alive());
        var problems = VFXCompiler.compile(graph(ctx)).errors();
        ctx.check("without a problem", problems.isEmpty(), List.of(), problems);
    }

    private static UIElement element(TestContext ctx, Model model) {
        return view(ctx).getModelElement(model);
    }

    private static ContextNodeModel update(TestContext ctx, String emitter) {
        var found = emitter(ctx, emitter);
        return found == null ? null : found.updates().getFirst();
    }

    private static List<Group> groups(TestContext ctx) {
        return VFXGroups.in(null, graph(ctx));
    }

    private static ContextNodeModel group(TestContext ctx, String name) {
        return groups(ctx).stream().filter(group -> group.name().equals(name)).map(Group::model).findFirst().orElse(null);
    }

    private static NodeModel input(TestContext ctx) {
        return groups(ctx).getFirst().inputNodes().getFirst();
    }

    private static BlockNodeModel turbulence(TestContext ctx) {
        return groups(ctx).getFirst().model().getBlocks().getFirst();
    }

    private static BlockNodeModel use(TestContext ctx, String emitter) {
        return update(ctx, emitter).getBlocks().stream().filter(block -> VFXGraph.nodeOf(block) instanceof GroupBlock).findFirst().orElse(null);
    }

    private static boolean offered(TestContext ctx, String key) {
        return ctx.query().type(TextElement.class).visible().where(element -> ((TextElement) element).getText().getString().startsWith(text(key))
                && element.getFirstAncestorOfType(ItemLibrary.class) != null).list().stream().findAny().isPresent();
    }

    /** From the top and the left. */
    private static UIElement button(UIElement around, int index) {
        var found = new ArrayList<UIElement>();
        collect(around, found);
        return found.get(index);
    }

    private static void collect(UIElement around, List<UIElement> found) {
        if (around.hasClass(BUTTON)) found.add(around);
        for (var child : around.getChildren()) collect(child, found);
    }
}
