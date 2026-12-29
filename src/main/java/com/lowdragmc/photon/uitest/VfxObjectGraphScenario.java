package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.editor.resource.BuiltinResourceProvider;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.editor.ui.EditorWindow;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.GraphEditorView;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import com.lowdragmc.photon.gui.editor.FXEditor;
import com.lowdragmc.photon.gui.editor.FXProject;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import java.util.List;
import java.util.Objects;
import org.lwjgl.glfw.GLFW;

import static com.lowdragmc.photon.uitest.VfxEditing.*;

/** From an object to a graph of its own, without a look into the library. */
@LDLRegisterClient(name = "vfx_object_graph", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxObjectGraphScenario implements UIScenario {
    private static final String EDIT = "__vfx-graph-row_edit__", NEW = "__vfx-graph-row_new__", BEGUN = "uitest begun";

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true).scenarioTimeoutMs(120_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("nothing left over", ctx -> clean())
                .openModularUI("photon editor", ctx -> new ModularUI(UI.of(EditorWindow.open(FXEditor.WINDOW_ID, FXEditor::new).setId("fx_editor")))
                        .shouldCloseOnEsc(false).shouldCloseOnKeyInventory(false))
                .awaitScreen(ModularUIScreen.class)
                .awaitModularUI()
                .waitUntil("the editor is laid out", ctx -> !ctx.query().type(FXEditor.class).list().isEmpty())
                .step("a fire", ctx -> {
                    var project = new FXProject();
                    var emitter = VfxTest.emitter(VFXPresets.path("fire"));
                    emitter.setName("the fire");
                    project.getFx().getFxData().objects().add(emitter);
                    KilaUiTestKit.editor(ctx).loadProject(project, null);
                    ctx.put("before", graphs());
                })
                .frames(20)
                .click("open the menu of the objects", ctx -> texts(KilaUiTestKit.editor(ctx).hierarchyView, "root").getFirst(), 1).frames(5);
        menu(s, text("ldlib.gui.editor.menu.new"), text("vfx_emitter"));
        s.ticks(5).step("the new one is what is worked on", ctx -> {
                    var editor = KilaUiTestKit.editor(ctx);
                    var chosen = editor.hierarchyView.treeList.getSelected();
                    ctx.require("it alone is selected", chosen.size() == 1);
                    var created = chosen.iterator().next().getKey();
                    ctx.put("created", created);
                    ctx.check("a vfx graph", created instanceof VFXEmitter);
                    ctx.check("its row is in sight", texts(editor.hierarchyView, created.getName()).size() == 1);
                    ctx.check("in the inspector", editor.inspectorView.inspector.getInspectedConfigurable() == created);
                })
                .screenshot("a new object")
                .step("take it back", ctx -> KilaUiTestKit.editor(ctx).historyView.undo()).ticks(3)
                .step("it is gone at once", ctx -> {
                    equal(ctx, "objects", 1L, emitters(ctx));
                    KilaUiTestKit.editor(ctx).historyView.redo();
                }).ticks(3)
                .step("and comes back as it was", ctx -> {
                    equal(ctx, "objects", 2L, emitters(ctx));
                    ctx.check("in the inspector", KilaUiTestKit.editor(ctx).inspectorView.inspector.getInspectedConfigurable() == ctx.get("created"));
                    KilaUiTestKit.editor(ctx).historyView.undo();
                }).ticks(3)
                .step("select it", ctx -> {
                    var editor = KilaUiTestKit.editor(ctx);
                    ctx.put("emitter", editor.runtime.objects.values().stream().filter(VFXEmitter.class::isInstance).findFirst().orElseThrow());
                    editor.inspectorView.inspect(ctx.<VFXEmitter>get("emitter"));
                })
                .ticks(3)
                .screenshot("the object");
        click(s, EDIT);
        s.ticks(10).step("a copy of its own", ctx -> {
                    ctx.check("one graph more", graphs().size() == ctx.<List<?>>get("before").size() + 1);
                    ctx.check("the object has it", graphs().contains(graphOf(ctx)));
                    equal(ctx, "is open", graphOf(ctx), opened(ctx).getRootPath());
                    ctx.check("to be changed", !opened(ctx).isReadOnly());
                    ctx.put("copy", graphOf(ctx));
                })
                .screenshot("edited");
        click(s, EDIT);
        s.ticks(5).step("the same again", ctx -> {
            equal(ctx, "the object", ctx.get("copy"), graphOf(ctx));
            equal(ctx, "open once", 1, ctx.query().type(GraphEditorView.class).list().size());
        });
        click(s, NEW);
        s.frames(5).screenshot("ways to begin");
        menu(s, text("photon.vfx.config.graph.empty"));
        s.frames(5).screenshot("its name")
                .type(BEGUN)
                .key(GLFW.GLFW_KEY_ENTER)
                .ticks(10)
                .step("a new one", ctx -> {
                    equal(ctx, "named so", BEGUN, VFXGraphResource.nameOf(graphOf(ctx)).getString());
                    equal(ctx, "is open", graphOf(ctx), opened(ctx).getRootPath());
                    equal(ctx, "one more", ctx.<List<?>>get("before").size() + 2, graphs().size());
                })
                .step("in words", VfxEditing::translated)
                .screenshot("begun")
                .teardown("clean up", ctx -> {
                    KilaUiTestKit.editor(ctx).closeCurrentProject(false, null);
                    clean();
                    VfxTest.clean();
                    ctx.mc().setScreen(null);
                });
    }

    private static IResourcePath graphOf(TestContext ctx) {
        return ctx.<VFXEmitter>get("emitter").getConfig().getGraph();
    }

    private static GraphEditorView opened(TestContext ctx) {
        return (GraphEditorView) ctx.query().type(GraphEditorView.class).visible().list().getLast().element();
    }

    private static List<IResourcePath> graphs() {
        return VFXGraphResource.INSTANCE.getResourceInstance().listAllResourceEntries().stream().map(entry -> entry.path())
                .filter(path -> path.getType() != BuiltinResourceProvider.TYPE).toList();
    }

    private static void clean() {
        var names = List.of(BEGUN, VFXGraphResource.nameOf(VFXPresets.path("fire")).getString());
        for (var provider : VFXGraphResource.INSTANCE.getResourceInstance().listWritableProviders()) {
            for (var path : graphs()) {
                var name = VFXGraphResource.nameOf(path).getString();
                if (provider.hasResource(path) && names.stream().anyMatch(each -> Objects.equals(each, name) || name.matches(java.util.regex.Pattern.quote(each) + "_\\d+"))) {
                    provider.removeResource(path);
                }
            }
        }
    }

    private static long emitters(TestContext ctx) {
        return KilaUiTestKit.editor(ctx).runtime.objects.values().stream().filter(VFXEmitter.class::isInstance).count();
    }
}
