package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.editor.resource.FileResourceProvider;
import com.lowdragmc.lowdraglib2.editor.ui.EditorWindow;
import com.lowdragmc.lowdraglib2.editor.ui.browser.FileOps;
import com.lowdragmc.lowdraglib2.editor.ui.resource.ResourceContainer;
import com.lowdragmc.lowdraglib2.editor.ui.resource.ResourceProviderContainer;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ElementBounds;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.lowdraglib2.uitest.input.Keys;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import com.lowdragmc.photon.client.vfx.graph.gui.VFXGraphView;
import com.lowdragmc.photon.gui.editor.FXEditor;
import com.lowdragmc.photon.gui.editor.FXProject;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import java.io.File;
import java.util.List;
import java.util.Objects;
import net.minecraft.nbt.CompoundTag;
import org.lwjgl.glfw.GLFW;

import static com.lowdragmc.photon.uitest.VfxEditing.*;

/** Graphs of the library are made, named, copied and taken away by hand. */
@LDLRegisterClient(name = "vfx_editor_library", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxEditorLibraryScenario implements UIScenario {
    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true).scenarioTimeoutMs(120_000);
    }

    /** Out of the library into the effect. */
    private static void dropped(ScenarioBuilder s) {
        s.drag("one onto the objects", ctx -> cell(ctx, "flame"), ctx -> at(editor(ctx).hierarchyView, 0.5f, 0.7f))
                .waitUntil("something plays it", ctx -> playing(ctx).size() == 1)
                .step("it is the selected one", ctx -> {
                    equal(ctx, "its graph", "flame", playing(ctx).getFirst().getConfig().getGraph().getResourceName().replaceAll("\\..*", ""));
                    equal(ctx, "its name", "flame", playing(ctx).getFirst().getName());
                    ctx.check("selected", editor(ctx).hierarchyView.treeList.getSelected().stream().anyMatch(node -> node.getKey() == playing(ctx).getFirst()));
                })
                .screenshot("dropped on the objects")
                .step("undo: the inspector, then the object", VfxEditorLibraryScenario::undoTwice)
                .waitUntil("it is gone", ctx -> playing(ctx).isEmpty())
                .drag("one into the scene", ctx -> cell(ctx, "flame"), ctx -> at(editor(ctx).sceneView.sceneEditor, 0.6f, 0.55f))
                .waitUntil("something plays it there", ctx -> playing(ctx).size() == 1)
                .ticks(5)
                .step("it stands on the blocks", ctx -> {
                    var at = playing(ctx).getFirst().transform().position();
                    ctx.log("dropped at " + at);
                    ctx.check("on top of one", Math.abs(at.y - Math.round(at.y)) < 1e-3, "a whole number", at.y);
                    ctx.check("not where the effect is", at.distance(editor(ctx).hierarchyView.getRuntime().root.transform().position()) > 0.2);
                })
                .check("the inspector shows it", ctx -> editor(ctx).inspectorView.inspector.getInspectedConfigurable() == playing(ctx).getFirst())
                .screenshot("dropped into the scene")
                .drag("another one onto its graph", ctx -> cell(ctx, "rain"), ctx -> at(ctx.query().withClass("__vfx-graph-row_select__").one().element(), 0.5f, 0.5f))
                .waitUntil("it plays that", ctx -> playing(ctx).getFirst().getConfig().getGraph().getResourceName().startsWith("rain"))
                .screenshot("another graph dropped on it")
                .step("undo the graph", ctx -> editor(ctx).historyView.undo())
                .waitUntil("the first graph is back", ctx -> playing(ctx).size() == 1 && playing(ctx).getFirst().getConfig().getGraph().getResourceName().startsWith("flame"))
                .step("undo the rest", VfxEditorLibraryScenario::undoTwice)
                .waitUntil("it is gone again", ctx -> playing(ctx).isEmpty());
    }

    /** To inspect something is a step of its own, as after a click on a row. */
    private static void undoTwice(TestContext ctx) {
        editor(ctx).historyView.undo();
        editor(ctx).historyView.undo();
    }

    private static float[] at(UIElement element, float across, float down) {
        var bounds = ElementBounds.of(element);
        return new float[]{bounds.x() + bounds.width() * across, bounds.y() + bounds.height() * down};
    }

    private static List<VFXEmitter> playing(TestContext ctx) {
        var runtime = editor(ctx).hierarchyView.getRuntime();
        return runtime == null ? List.of() : runtime.fxData.objects().stream().filter(VFXEmitter.class::isInstance).map(VFXEmitter.class::cast).toList();
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.openModularUI("the editor", ctx -> new ModularUI(UI.of(EditorWindow.open(FXEditor.WINDOW_ID, FXEditor::new).setId("fx_editor")))
                        .shouldCloseOnEsc(false).shouldCloseOnKeyInventory(false))
                .awaitScreen(ModularUIScreen.class)
                .awaitModularUI()
                .waitUntil("the editor is laid out", ctx -> !ctx.query().type(FXEditor.class).list().isEmpty())
                .step("a folder with two graphs", ctx -> {
                    editor(ctx).loadProject(FXProject.TYPE.newEmptyProject(), null);
                    var folder = new File(ctx.mc().gameDirectory, "photon-uitest/vfx-library");
                    FileOps.deleteRecursively(folder);
                    ctx.require("the folder", folder.mkdirs());
                    ctx.put("folder", folder);
                    var library = VFXGraphResource.INSTANCE.getResourceInstance();
                    var provider = new FileResourceProvider<>(library, folder);
                    provider.setName("uitest_graphs");
                    for (var name : List.of("ember", "rain")) {
                        provider.addResource(provider.createSubPath(name), VFXGraphResource.INSTANCE.serializeGraphResource(VFXPresets.all().get("guardian").get()));
                    }
                    library.addCustomProvider(provider);
                    ctx.put("provider", provider);
                    EditorViews.show(editor(ctx).resourceView);
                    editor(ctx).resourceView.selectResourceInstance(VFXGraphResource.INSTANCE);
                    library(ctx).loadResource();
                    library(ctx).selectProvider(provider);
                })
                .waitUntil("both are there", ctx -> cell(ctx, "ember") != null && cell(ctx, "rain") != null)
                .frames(5);

        s.click("one", ctx -> cell(ctx, "ember"), 1).frames(5);
        menu(s, text("ldlib.gui.editor.menu.rename"));
        s.ticks(5)
                .step("the field is over the name, and has the keyboard", ctx -> {
                    var field = field(ctx);
                    ctx.check("has the keyboard", field.isFocused());
                    equal(ctx, "has the name", "ember", field.getText());
                    ElementBounds at = ElementBounds.of(field), cell = ElementBounds.of(cell(ctx, ""));
                    ctx.check("on the cell", at.x() < cell.right() && cell.x() < at.right() && at.y() < cell.bottom() && cell.y() < at.bottom(), cell, at);
                    ctx.check("large enough", at.height() >= 14 && at.width() >= 80, "80 x 14", at);
                })
                .screenshot("rename from the menu")
                .type("flame").key(Keys.ENTER)
                .waitUntil("it has the new name", ctx -> cell(ctx, "flame") != null && cell(ctx, "ember") == null)
                .check("in the folder as well", ctx -> file(ctx, "flame").exists() && !file(ctx, "ember").exists())
                .check("it is still the selected one", ctx -> selected(ctx).equals("flame"))
                .frames(3)
                .key(GLFW.GLFW_KEY_F2).ticks(3)
                .check("F2 does the same at once", ctx -> ctx.query().withClass(ResourceProviderContainer.CLASS_RENAME_FIELD).count() == 1)
                .screenshot("rename by F2")
                .type("nothing").key(Keys.ESCAPE).ticks(3)
                .step("Esc leaves the name", ctx -> {
                    ctx.check("no field", ctx.query().withClass(ResourceProviderContainer.CLASS_RENAME_FIELD).count() == 0);
                    ctx.check("the old name", cell(ctx, "flame") != null);
                    ctx.check("the editor is open", ctx.ui() != null && !ctx.query().type(FXEditor.class).list().isEmpty());
                });

        s.click("one", ctx -> cell(ctx, "flame"), 1).frames(5);
        menu(s, text("ldlib.gui.editor.menu.add_resource"));
        s.ticks(5)
                .step("the new one is waiting for a name", ctx -> ctx.check("a field", field(ctx).isFocused()))
                .screenshot("a new graph")
                .type("smoke").key(Keys.ENTER)
                .waitUntil("it has that", ctx -> cell(ctx, "smoke") != null)
                .check("in the folder", ctx -> file(ctx, "smoke").exists());

        s.click("one", ctx -> cell(ctx, "smoke"), 1).frames(5);
        menu(s, text("ldlib.gui.editor.menu.copy"));
        s.ticks(3)
                .screenshot("copy")
                .step("the name of the copy is to be typed", ctx -> ctx.check("has the keyboard",
                        ctx.requireUI().getFocusedElement() != null && ctx.requireUI().getFocusedElement().hasClass("__copy-name-field__")))
                .type("smoke_two").key(Keys.ENTER)
                .waitUntil("there are two", ctx -> cell(ctx, "smoke_two") != null && cell(ctx, "smoke") != null)
                .key(Keys.DELETE).ticks(3)
                .screenshot("delete")
                .key(Keys.ENTER)
                .waitUntil("it is gone", ctx -> cell(ctx, "smoke_two") == null)
                .check("from the folder as well", ctx -> !file(ctx, "smoke_two").exists())
                .frames(3)
                .key(GLFW.GLFW_KEY_Z, Keys.MOD_CONTROL)
                .waitUntil("and back", ctx -> cell(ctx, "smoke_two") != null)
                .screenshot("back again");
        dropped(s);
        s.step("open the choice of a graph", ctx -> {
                    var provider = ctx.<FileResourceProvider<CompoundTag>>get("provider");
                    ctx.put("dialog", VFXGraphResource.INSTANCE.getResourceInstance()
                            .createSelectorDialog(300, 100, tag -> { }, null, provider.createSubPath("rain")).show(ctx.requireUI()));
                })
                .ticks(5)
                .click("one in there", ctx -> cellIn(ctx, "rain"), 1).frames(5);
        menu(s, text("ldlib.gui.editor.menu.rename"));
        s.ticks(5)
                .hover("the field", VfxEditorLibraryScenario::field).frames(3)
                .check("it is on top of the dialog", ctx -> field(ctx).isFocused() && field(ctx).isSelfOrChildHover())
                .screenshot("rename in the choice of a graph")
                .type("drizzle").key(Keys.ENTER)
                .waitUntil("it has that name", ctx -> cellIn(ctx, "drizzle") != null)
                .check("the dialog is still open", ctx -> ctx.<Dialog>get("dialog").getParent() != null)
                .key(Keys.ESCAPE).ticks(3)
                .check("Esc closes it, and only that", ctx -> ctx.<Dialog>get("dialog").getParent() == null && !ctx.query().type(FXEditor.class).list().isEmpty())
                .step("no project is open", ctx -> editor(ctx).closeCurrentProject(false, null)).ticks(5)
                .step("its graphs are there all the same", ctx -> {
                    ctx.require("no project", editor(ctx).getCurrentProject() == null);
                    editor(ctx).resourceView.getAssetBrowser().openDirectory(ctx.get("folder"));
                }).ticks(5).screenshot("graphs without a project");
        twice(s, "one of them", ctx -> texts(editor(ctx).resourceView.getAssetBrowser(), "drizzle.vfx_graph.nbt").getFirst());
        s.timeoutMs(30_000).ticks(10)
                .check("in a new effect", ctx -> editor(ctx).getCurrentProject() instanceof FXProject)
                .check("where it can be edited", ctx -> ctx.query().type(VFXGraphView.class).visible().count() == 1)
                .screenshot("a graph without a project")
                .teardown("the library as it was", ctx -> {
                    FileResourceProvider<CompoundTag> provider = ctx.get("provider");
                    if (provider != null) VFXGraphResource.INSTANCE.getResourceInstance().removeCustomProvider(provider);
                    File folder = ctx.get("folder");
                    if (folder != null) FileOps.deleteRecursively(folder);
                    ctx.mc().setScreen(null);
                });
    }

    private static FXEditor editor(TestContext ctx) {
        return (FXEditor) ctx.query().type(FXEditor.class).list().getFirst().element();
    }

    @SuppressWarnings("unchecked")
    private static ResourceContainer<CompoundTag> library(TestContext ctx) {
        return (ResourceContainer<CompoundTag>) editor(ctx).resourceView.getResourceTabs().get(VFXGraphResource.INSTANCE).getContent();
    }

    private static ResourceProviderContainer<CompoundTag> graphs(TestContext ctx) {
        return library(ctx).getSelectedProviderContainer();
    }

    private static UIElement cell(TestContext ctx, String name) {
        return cell(graphs(ctx), name);
    }

    private static UIElement cellIn(TestContext ctx, String name) {
        return cell((ResourceProviderContainer<?>) ctx.query().type(ResourceProviderContainer.class).visible()
                .where(ctx.<Dialog>get("dialog")::isAncestorOf).list().getFirst().element(), name);
    }

    private static UIElement cell(ResourceProviderContainer<?> graphs, String name) {
        return graphs.scrollerView.viewContainer.getChildren().stream()
                .filter(cell -> cell.getChildren().getLast() instanceof TextElement label && label.getText().getString().equals(name)).findFirst().orElse(null);
    }

    private static String selected(TestContext ctx) {
        return graphs(ctx).getNameSupplier().apply(Objects.requireNonNull(graphs(ctx).getSelected()));
    }

    private static TextField field(TestContext ctx) {
        return (TextField) ctx.query().withClass(ResourceProviderContainer.CLASS_RENAME_FIELD).one().element();
    }

    private static File file(TestContext ctx, String name) {
        return new File(ctx.<File>get("folder"), name + VFXGraphResource.INSTANCE.getFileExtension());
    }
}
