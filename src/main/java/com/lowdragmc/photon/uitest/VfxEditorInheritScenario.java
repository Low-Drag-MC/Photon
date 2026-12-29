package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.editor.resource.IResourceProvider;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ItemLibraryPanel;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.GraphEditorView;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.BlockNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.compiler.VFXCompiler;
import com.lowdragmc.photon.client.vfx.graph.VFXArrangement;
import com.lowdragmc.photon.client.vfx.graph.VFXEdits;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VFXBlock;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.inherit.Inheritance;
import com.lowdragmc.photon.gui.editor.resource.GraphLibrary;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import static com.lowdragmc.photon.uitest.VfxEditing.*;

/** Emitters that follow one of the library in the editor: made, changed, reverted and saved with the mouse. */
@LDLRegisterClient(name = "vfx_editor_inherit", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxEditorInheritScenario implements UIScenario {
    private static final String TAG = "__vfx-editor_parent__", TITLE = "__vfx-editor_title__";
    private static final List<IResourcePath> SAVED = new ArrayList<>();

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true).scenarioTimeoutMs(120_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("an emitter in the library", ctx -> {
            var graph = new VFXGraph(false);
            var system = new VfxGraphs(graph).capacity(64).burst(40).start(SetAttributeBlock.Lifetime.class, 200f);
            VFXGraph.setOption(system.initialize, InitializeContext.NAME, "smoke");
            VFXGraph.setInput(system.each(GravityBlock.class), "force", new Vector3f(0, -0.1f, 0));
            VFXGraph.setInput(system.each(DragBlock.class), "drag", 0.5f);
            VFXArrangement.apply(graph);
            SAVED.add(GraphLibrary.add(provider(), "uitest_smoke", VFXGraphResource.INSTANCE.serializeGraphResource(graph)));
        });
        open(s, "an editor", () -> new VFXGraph(false));
        followed(s);
        changed(s);
        removed(s);
        entered(s);
        published(s);
        reparented(s);
        missing(s);
        s.teardown("close it", ctx -> {
            SAVED.forEach(provider()::removeResource);
            SAVED.clear();
            ctx.mc().setScreen(null);
        });
    }

    private static void followed(ScenarioBuilder s) {
        s.click("the tool for emitters", ctx -> last(ctx, text("photon.vfx.editor.add_emitter")), 0).frames(5);
        s.type("inherit uitest_smoke").frames(3).key(GLFW.GLFW_KEY_ENTER).ticks(15)
                .step("there it is", ctx -> {
                    ctx.require("an emitter", emitter(ctx, "smoke") != null);
                    ctx.check("that says what it follows", !texts(tag(ctx), "uitest_smoke ▸ smoke").isEmpty());
                    ctx.check("selected", view(ctx).isSelected(emitter(ctx, "smoke").initialize()));
                    ctx.check("with all modules", drag(ctx) != null && gravity(ctx) != null);
                    differs(ctx, 0);
                    plays(ctx);
                })
                .screenshot("inherited");
        click(s, UNDO);
        s.step("not yet", ctx -> equal(ctx, "emitters", 0, emitters(ctx).size()));
        click(s, REDO);
        s.step("and again", ctx -> ctx.require("an emitter", emitter(ctx, "smoke") != null));
    }

    private static void changed(ScenarioBuilder s) {
        s.step("show the values of a module", ctx -> {
                    view(ctx).setUnfolded(drag(ctx), true);
                    view(ctx).rebuildGraphUI();
                    view(ctx).reveal(drag(ctx));
                })
                .frames(8)
                .click("one of them", ctx -> typing(ctx, setting(ctx, rowOf(ctx, drag(ctx)), "vfx.port.drag")), 0)
                .key(GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_CONTROL)
                .type("3")
                .key(GLFW.GLFW_KEY_ENTER)
                .ticks(12)
                .step("it is its own now", ctx -> {
                    equal(ctx, "the value", 3f, value(drag(ctx), "drag"));
                    ctx.check("marked", setting(ctx, rowOf(ctx, drag(ctx)), "vfx.port.drag").isOverridden());
                    differs(ctx, 1);
                })
                .screenshot("a value of its own")
                .click("right-click it", ctx -> setting(ctx, rowOf(ctx, drag(ctx)), "vfx.port.drag").label, 1)
                .frames(5);
        menu(s, text("photon.vfx.inherit.revert"));
        s.ticks(12)
                .step("as in the library", ctx -> {
                    equal(ctx, "the value", 0.5f, value(drag(ctx), "drag"));
                    ctx.check("not marked", !setting(ctx, rowOf(ctx, drag(ctx)), "vfx.port.drag").isOverridden());
                    differs(ctx, 0);
                });
        click(s, UNDO);
        s.ticks(2)
                .step("or not", ctx -> {
                    equal(ctx, "the value", 3f, value(drag(ctx), "drag"));
                    differs(ctx, 1);
                    select(ctx, List.of(drag(ctx)));
                })
                .frames(3)
                .step("the inspector says so too", ctx -> ctx.check("marked", ctx.query().type(Configurator.class).visible()
                        .where(row -> ((Configurator) row).isOverridden() && !view(ctx).getModelElement(emitter(ctx, "smoke").initialize()).isAncestorOf(row)).list().size() == 1))
                .step("fold it", ctx -> {
                    view(ctx).setUnfolded(drag(ctx), false);
                    view(ctx).rebuildGraphUI();
                    select(ctx, List.of(drag(ctx)));
                })
                .frames(5)
                .click("right-click the module", ctx -> rowOf(ctx, drag(ctx)), 1)
                .frames(5);
        menu(s, text("photon.vfx.inherit.revert"));
        s.ticks(5).step("the same from there", ctx -> {
            equal(ctx, "the value", 0.5f, value(drag(ctx), "drag"));
            differs(ctx, 0);
        });
    }

    private static void removed(ScenarioBuilder s) {
        s.click("choose a module", ctx -> rowOf(ctx, gravity(ctx)), 0)
                .key(GLFW.GLFW_KEY_DELETE)
                .ticks(3)
                .step("do without it", ctx -> {
                    ctx.check("gone", gravity(ctx) == null);
                    differs(ctx, 1);
                    view(ctx).edit(() -> new VFXEdits(graph(ctx)).add(emitter(ctx, "smoke").updates().getFirst(), TurbulenceBlock.class, 0));
                })
                .ticks(5)
                .step("and have another", ctx -> differs(ctx, 2))
                .screenshot("without one and with another")
                .click("the button of the parent", ctx -> inside(tag(ctx), BUTTON), 0)
                .frames(5);
        menu(s, text("photon.vfx.inherit.restore"), text("vfx_update") + " ▸ " + text("vfx_gravity"));
        s.ticks(5)
                .step("it is back", ctx -> {
                    ctx.check("there", gravity(ctx) != null);
                    differs(ctx, 1);
                })
                .click("the title of the card", ctx -> inside(view(ctx).getModelElement(emitter(ctx, "smoke").initialize()), TITLE), 1)
                .frames(5);
        menu(s, text("photon.vfx.inherit"), text("photon.vfx.inherit.revert_all"));
        s.ticks(5)
                .step("nothing of its own", ctx -> {
                    ctx.check("without the other", block(ctx, "smoke", TurbulenceBlock.class) == null);
                    differs(ctx, 0);
                    plays(ctx);
                });
        click(s, UNDO);
        s.ticks(2).step("or with it", ctx -> differs(ctx, 1));
    }

    private static void entered(ScenarioBuilder s) {
        twice(s, "go to the parent", VfxEditorInheritScenario::tag);
        s.ticks(5)
                .step("it is open", ctx -> {
                    ctx.require("in place of the other", view(ctx).savedAt() != null && view(ctx).savedAt().equals(SAVED.getFirst()));
                    ctx.check("with its card selected", view(ctx).isSelected(emitter(ctx, "smoke").initialize()));
                    view(ctx).setUnfolded(drag(ctx), true);
                    view(ctx).rebuildGraphUI();
                })
                .frames(8)
                .click("the value there", ctx -> typing(ctx, setting(ctx, rowOf(ctx, drag(ctx)), "vfx.port.drag")), 0)
                .key(GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_CONTROL)
                .type("0.8")
                .key(GLFW.GLFW_KEY_ENTER)
                .ticks(12)
                .step("save it and go back", ctx -> {
                    ctx.<GraphEditorView>get("view").notifySaved();
                    ctx.<GraphEditorView>get("view").popToLevel(0);
                })
                .ticks(15)
                .step("the emitter went along", ctx -> {
                    equal(ctx, "the value", 0.8f, value(drag(ctx), "drag"));
                    ctx.check("with what is its own", block(ctx, "smoke", TurbulenceBlock.class) != null);
                    differs(ctx, 1);
                    plays(ctx);
                });
        click(s, UNDO);
        s.ticks(5).step("whatever is undone here", ctx -> equal(ctx, "the value", 0.8f, value(drag(ctx), "drag")));
        click(s, REDO);
        s.ticks(5);
    }

    private static void published(ScenarioBuilder s) {
        s.step("one that follows none", ctx -> {
                    view(ctx).edit(() -> {
                        var system = graph(ctx).system().named("jet");
                        system.spawner();
                        system.output(QuadOutputContext.class);
                    });
                    view(ctx).arrange();
                })
                .ticks(5)
                .step("select it", ctx -> select(ctx, List.of(emitter(ctx, "jet").initialize())))
                .click("right-click it", ctx -> inside(view(ctx).getModelElement(emitter(ctx, "jet").initialize()), TITLE), 1)
                .frames(5)
                .hover("save it", ctx -> entry(ctx, text("photon.vfx.inherit.publish")))
                .frames(5)
                .click("to the first", ctx -> entry(ctx, provider().getDisplayName().getString()), 0)
                .ticks(15)
                .step("it follows its copy", ctx -> {
                    var link = Inheritance.linkOf(emitter(ctx, "jet").initialize());
                    ctx.require("in the library", link.exists());
                    SAVED.add(link.vfxGraph());
                    equal(ctx, "differences", 0, new Inheritance(graph(ctx)).differences(emitter(ctx, "jet")).count());
                    equal(ctx, "which has nothing else", 1, Inheritance.parentsIn(link.vfxGraph()).size());
                })
                .screenshot("saved as a parent");
    }

    private static void reparented(ScenarioBuilder s) {
        s.click("the button of the parent", ctx -> inside(tag(ctx), BUTTON), 0).frames(5);
        menu(s, text("photon.vfx.inherit.change"));
        s.type("jet").frames(5).screenshot("the others");
        twice(s, "the other", ctx -> ctx.query().withText("jet").visible().where(found -> found.getFirstAncestorOfType(ItemLibraryPanel.class) != null
                && found.getFirstAncestorOfType(TextField.class) == null && !(found instanceof TextField)).list().getFirst().element());
        s.ticks(5)
                .step("it follows the other", ctx -> {
                    equal(ctx, "from", SAVED.getLast(), Inheritance.linkOf(emitter(ctx, "smoke").initialize()).vfxGraph());
                    ctx.check("says so", !texts(tag(ctx), "jet ▸ jet").isEmpty());
                    ctx.check("without what the first had", drag(ctx) == null && gravity(ctx) == null);
                    ctx.check("with what is its own", block(ctx, "smoke", TurbulenceBlock.class) != null);
                });
        click(s, UNDO);
        s.ticks(3)
                .step("or the first again", ctx -> {
                    ctx.check("with its modules", drag(ctx) != null && gravity(ctx) != null);
                    select(ctx, List.of(emitter(ctx, "smoke").initialize()));
                })
                .click("the button of the parent", ctx -> inside(tag(ctx), BUTTON), 0)
                .frames(5);
        menu(s, text("photon.vfx.inherit.release"));
        s.ticks(5).step("it is on its own", ctx -> {
            ctx.check("without a line for a parent", inside(view(ctx).getModelElement(emitter(ctx, "smoke").initialize()), TAG) == null);
            ctx.check("as it was", drag(ctx) != null && gravity(ctx) != null && block(ctx, "smoke", TurbulenceBlock.class) != null);
            plays(ctx);
        });
        click(s, UNDO);
        s.ticks(3).step("or not", ctx -> ctx.check("it has a parent", inside(view(ctx).getModelElement(emitter(ctx, "smoke").initialize()), TAG) != null));
    }

    private static void missing(ScenarioBuilder s) {
        s.step("take the parent away", ctx -> {
                    provider().removeResource(SAVED.removeFirst());
                    view(ctx).rebuildGraphUI();
                })
                .ticks(5)
                .step("the emitter stays", ctx -> {
                    ctx.check("with what it has", drag(ctx) != null && gravity(ctx) != null);
                    ctx.check("and says what it misses", !texts(tag(ctx), Component.translatable("photon.vfx.inherit.missing", "uitest_smoke ▸ smoke").getString()).isEmpty());
                    plays(ctx);
                })
                .screenshot("without its parent")
                .click("the button of the parent", ctx -> inside(tag(ctx), BUTTON), 0)
                .frames(5)
                .step("it can have another", ctx -> {
                    entry(ctx, text("photon.vfx.inherit.change"));
                    ctx.check("there is nothing to open", ctx.query().type(TextElement.class).withText(text("photon.vfx.inherit.open")).visible().list().isEmpty());
                })
                .key(GLFW.GLFW_KEY_ESCAPE)
                .frames(3);
    }

    // ---- eyes ----------------------------------------------------------------------------------

    private static IResourceProvider<CompoundTag> provider() {
        return VFXGraphResource.INSTANCE.getResourceInstance().listWritableProviders().getFirst();
    }

    /** In the graph, and as the card of the first emitter says it. */
    private static void differs(TestContext ctx, int count) {
        equal(ctx, "differences", count, new Inheritance(graph(ctx)).differences(emitter(ctx, "smoke")).count());
        ctx.check("the card says so", !texts(tag(ctx), count == 0 ? "" : Component.translatable("photon.vfx.inherit.count", count).getString()).isEmpty());
    }

    private static UIElement tag(TestContext ctx) {
        var tag = inside(view(ctx).getModelElement(emitter(ctx, "smoke").initialize()), TAG);
        ctx.require("a line for the parent", tag != null);
        return tag;
    }

    private static UIElement rowOf(TestContext ctx, BlockNodeModel module) {
        return view(ctx).getModelElement(module);
    }

    private static BlockNodeModel drag(TestContext ctx) {
        return block(ctx, "smoke", DragBlock.class);
    }

    private static BlockNodeModel gravity(TestContext ctx) {
        return block(ctx, "smoke", GravityBlock.class);
    }

    private static BlockNodeModel block(TestContext ctx, String emitter, Class<? extends VFXBlock> type) {
        return emitter(ctx, emitter).sections().stream().map(ContextNodeModel::getBlocks).flatMap(List::stream)
                .filter(block -> type.isInstance(VFXGraph.nodeOf(block))).findFirst().orElse(null);
    }

    private static void plays(TestContext ctx) {
        var systems = view(ctx).getPreviewTool().emitter().instance();
        ctx.check("it plays", systems.alive() > 20, "> 20", systems.alive());
        var problems = VFXCompiler.compile(graph(ctx)).errors();
        ctx.check("without a problem", problems.isEmpty(), List.of(), problems);
    }
}
