package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.editor.resource.BuiltinResourceProvider;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.editor.resource.IResourceProvider;
import com.lowdragmc.lowdraglib2.editor.ui.EditorWindow;
import com.lowdragmc.lowdraglib2.editor.ui.resource.ResourceContainer;
import com.lowdragmc.lowdraglib2.editor.ui.resource.ResourceProviderContainer;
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
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.vfx.graph.EmitterTemplates;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXGraphModel;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import com.lowdragmc.photon.client.vfx.graph.gui.GraphPicture;
import com.lowdragmc.photon.client.vfx.graph.gui.PreviewPicture;
import com.lowdragmc.photon.client.vfx.graph.gui.VFXGraphView;
import com.lowdragmc.photon.client.vfx.graph.gui.VFXPreviewTool;
import com.lowdragmc.photon.gui.editor.FXEditor;
import com.lowdragmc.photon.gui.editor.FXProject;
import com.lowdragmc.photon.gui.editor.resource.GraphLibrary;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;

import static com.lowdragmc.photon.uitest.VfxEditing.*;

/** The pictures graphs have in the lists: those that come with Photon, and those that are saved with one's own. */
@LDLRegisterClient(name = "vfx_editor_pictures", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxEditorPicturesScenario implements UIScenario {
    private static final String NAME = "uitest_picture";
    private static IResourcePath path;

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("all of Photon's have one", ctx -> {
                    for (var name : VFXPresets.all().keySet()) has(ctx, name);
                    for (var name : EmitterTemplates.all().keySet()) has(ctx, "template/" + name);
                })
                .step("a graph of one's own", ctx -> path = GraphLibrary.add(provider(), NAME, VFXGraphResource.INSTANCE.serializeGraphResource(new VFXGraph())))
                .openModularUI("photon editor", ctx -> new ModularUI(UI.of(EditorWindow.open(FXEditor.WINDOW_ID, FXEditor::new).setId("fx_editor")))
                        .shouldCloseOnEsc(false).shouldCloseOnKeyInventory(false))
                .awaitScreen(ModularUIScreen.class).awaitModularUI()
                .waitUntil("the editor is laid out", ctx -> !ctx.query().type(FXEditor.class).list().isEmpty())
                .step("an empty project", ctx -> editor(ctx).loadProject(FXProject.TYPE.newEmptyProject(), null))
                .waitUntil("its resources", ctx -> editor(ctx).resourceView.getResources().containsKey(VFXGraphResource.INSTANCE))
                .step("the graphs", ctx -> {
                    EditorViews.show(editor(ctx).resourceView);
                    editor(ctx).resourceView.selectResourceInstance(VFXGraphResource.INSTANCE);
                })
                .frames(20)
                .screenshot("built in")
                .step("by the name that is shown, or its own", ctx -> {
                    var panel = panel(ctx, true);
                    panel.setSearchText(text("photon.vfx.preset.chain_lightning"));
                    ctx.check("shown", seen(panel) == 1, 1, seen(panel));
                    panel.setSearchText("chain_l");
                    ctx.check("its own", seen(panel) == 1, 1, seen(panel));
                    panel.setSearchText("");
                })
                .step("one's own", ctx -> {
                    container(ctx).selectProvider(provider());
                    // others may have been left there
                    panel(ctx, false).setSearchText(NAME);
                })
                .frames(10)
                .step("it has none yet", ctx -> ctx.check("the icon", !hasOwn(ctx)))
                .step("open it", ctx -> panel(ctx, false).editResource(path))
                .waitUntil("it plays", ctx -> editing(ctx) != null && tool(ctx).instance() != null)
                .timeoutMs(20_000).waitUntil("for a while", ctx -> tool(ctx).seconds() > 3)
                .step("no reason to save it", ctx -> {
                    ctx.check("there is a picture", tool(ctx).getPicture().getPng() != null);
                    ctx.check("nothing has changed", !editing(ctx).saveButton.isActive());
                })
                .step("save it", ctx -> editing(ctx).notifySaved())
                .frames(10)
                .step("with a picture", ctx -> {
                    var png = VFXGraphModel.pictureOf(provider().getResource(path));
                    ctx.require("saved", png != null);
                    ctx.check("of the effect", colors(png) > 20, "> 20 colours", colors(png));
                    ctx.put("png", png);
                    EditorViews.show(editor(ctx).resourceView);
                })
                .waitUntil("the list shows it", VfxEditorPicturesScenario::hasOwn)
                .screenshot("one's own")
                .step("put the list elsewhere", ctx -> {
                    var list = editor(ctx).resourceView;
                    var parent = list.getParent();
                    int at = parent.getChildren().indexOf(list);
                    parent.removeChild(list);
                    ctx.check("nothing is kept of what is not shown", !hasOwn(ctx));
                    parent.addChildAt(list, at);
                })
                .waitUntil("it still shows it", VfxEditorPicturesScenario::hasOwn);
        s.step("this very moment", ctx -> {
                    tool(ctx).setPaused(true);
                    tool(ctx).seek(0.6f);
                })
                .ticks(10)
                .step("is to be it", ctx -> tool(ctx).getPicture().keep(true))
                .ticks(10)
                .step("save that", ctx -> editing(ctx).notifySaved())
                .step("go on", ctx -> tool(ctx).setPaused(false))
                .ticks(40)
                .step("save it once more", ctx -> {
                    ctx.put("kept", VFXGraphModel.pictureOf(provider().getResource(path)));
                    ctx.check("another than before", !Arrays.equals(ctx.<byte[]>get("png"), ctx.<byte[]>get("kept")));
                    editing(ctx).notifySaved();
                    ctx.check("still that", Arrays.equals(ctx.<byte[]>get("kept"), VFXGraphModel.pictureOf(provider().getResource(path))));
                    var again = VFXGraphResource.INSTANCE.deserializeGraphResource(provider().getResource(path), null);
                    ctx.check("known when it is opened", Arrays.equals(ctx.<byte[]>get("kept"), ((VFXGraphModel) again.graphModel).getPicture()));
                    ctx.check("also that it stays", ((VFXGraphModel) again.graphModel).getPreview().getBoolean("picture"));
                    ctx.check("no part of what it is", VFXGraphModel.pictureOf(VFXGraphResource.INSTANCE.serializeGraphResource(again)) == null);
                });
        s.step("a broken one", ctx -> {
                    provider().addResource(path, VFXGraphModel.withPicture(provider().getResource(path).copy(), new byte[]{1, 2, 3}));
                    panel(ctx, false).reloadSpecificResource(path);
                })
                .frames(20)
                .step("is none", ctx -> ctx.check("the icon", !hasOwn(ctx)));
        s.teardown("close the editor", ctx -> {
            provider().removeResource(path);
            ctx.mc().setScreen(null);
        });
    }

    private static void has(TestContext ctx, String name) {
        ctx.check(name, Minecraft.getInstance().getResourceManager().getResource(Photon.id("textures/vfx_graph/" + name + ".png")).isPresent());
    }

    private static int colors(byte[] png) {
        try (var image = NativeImage.read(png)) {
            if (image.getWidth() != PreviewPicture.SIZE) return 0;
            return (int) Arrays.stream(image.getPixelsRGBA()).distinct().count();
        } catch (IOException e) {
            return 0;
        }
    }

    private static IResourceProvider<CompoundTag> provider() {
        return VFXGraphResource.INSTANCE.getResourceInstance().listWritableProviders().getFirst();
    }

    private static FXEditor editor(TestContext ctx) {
        return ctx.query().type(FXEditor.class).one().as(FXEditor.class);
    }

    private static GraphEditorView editing(TestContext ctx) {
        var found = ctx.query().type(GraphEditorView.class).list();
        return found.isEmpty() ? null : found.getLast().as(GraphEditorView.class);
    }

    private static VFXPreviewTool tool(TestContext ctx) {
        return ((VFXGraphView) editing(ctx).getCurrentView()).getPreviewTool();
    }

    private static boolean hasOwn(TestContext ctx) {
        return ctx.query().type(GraphPicture.class).visible().list().stream().anyMatch(found -> found.as(GraphPicture.class).hasOwn());
    }

    private static int seen(ResourceProviderContainer<?> panel) {
        return (int) VFXPresets.all().keySet().stream().filter(name -> panel.matchesSearch(panel.resourceProvider.createSubPath(name))).count();
    }

    private static ResourceProviderContainer<?> panel(TestContext ctx, boolean builtIn) {
        return ctx.query().type(ResourceProviderContainer.class).visible().list().stream().map(found -> (ResourceProviderContainer<?>) found.element())
                .filter(found -> builtIn ? found.resourceProvider.getType() == BuiltinResourceProvider.TYPE : found.resourceProvider == provider())
                .findFirst().orElseThrow();
    }

    @SuppressWarnings("unchecked")
    private static ResourceContainer<CompoundTag> container(TestContext ctx) {
        return (ResourceContainer<CompoundTag>) ctx.query().type(ResourceContainer.class).visible().list().getFirst().element();
    }
}
