package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.editor.resource.BuiltinPath;
import com.lowdragmc.lowdraglib2.editor.ui.EditorWindow;
import com.lowdragmc.lowdraglib2.editor.ui.resource.ResourceContainer;
import com.lowdragmc.lowdraglib2.editor.ui.resource.ResourceProviderContainer;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.IMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.gui.editor.FXEditor;
import com.lowdragmc.photon.gui.editor.FXProject;
import com.lowdragmc.photon.gui.editor.resource.MaterialResource;
import com.lowdragmc.photon.gui.editor.resource.TextureResource;
import java.util.Collection;

/** Where an artist finds the library: the resource panel, and the dialog a material is chosen in. */
@LDLRegisterClient(name = "vfx_looks_library", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxLooksLibraryScenario implements UIScenario {
    private static final BuiltinPath CIRCLE = new BuiltinPath("magic:circle_seal");

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.openModularUI("photon editor", ctx -> new ModularUI(UI.of(EditorWindow.open(FXEditor.WINDOW_ID, FXEditor::new).setId("fx_editor")))
                        .shouldCloseOnEsc(false).shouldCloseOnKeyInventory(false))
                .awaitScreen(ModularUIScreen.class)
                .awaitModularUI()
                .waitUntil("the editor is laid out", ctx -> !ctx.query().type(FXEditor.class).list().isEmpty())
                .step("an empty project", ctx -> editor(ctx).loadProject(FXProject.TYPE.newEmptyProject(), null))
                .waitUntil("its resources", ctx -> editor(ctx).resourceView.getResources().containsKey(MaterialResource.INSTANCE))
                .step("the materials", ctx -> {
                    EditorViews.show(editor(ctx).resourceView);
                    editor(ctx).resourceView.selectResourceInstance(MaterialResource.INSTANCE);
                })
                .frames(20)
                .screenshot("materials");
        for (var group : new String[]{"fire", "nature", "magic"}) {
            s.step(group, ctx -> materials(ctx).selectProvider(MaterialResource.INSTANCE.getResourceInstance().getBuiltinProviders().values().stream()
                            .flatMap(Collection::stream).filter(p -> p.getName().equals(group)).findFirst().orElseThrow()))
                    .frames(20).screenshot(group);
        }
        s.step("the names are words", ctx -> {
                    var name = panel(ctx).getNameSupplier().apply(CIRCLE);
                    ctx.check("a circle", !name.equals("circle_seal") && !name.contains(":"), "a name", name);
                    panel(ctx).setSearchText(name.substring(0, 4));
                })
                .frames(3)
                .step("found by a name", ctx -> {
                    ctx.check("the circle", panel(ctx).matchesSearch(CIRCLE));
                    ctx.check("and nothing else", !panel(ctx).matchesSearch(new BuiltinPath("magic:rune")));
                    panel(ctx).setSearchText("circle_s");
                })
                .frames(3)
                .step("or as it is called in a file", ctx -> {
                    ctx.check("the circle", panel(ctx).matchesSearch(CIRCLE));
                    panel(ctx).setSearchText("");
                })
                .step("the textures", ctx -> editor(ctx).resourceView.selectResourceInstance(TextureResource.INSTANCE))
                .frames(20).screenshot("textures")
                .step("choose a material", ctx -> {
                    var mui = ctx.query().type(FXEditor.class).one().element().getModularUI();
                    MaterialResource.INSTANCE.getResourceInstance().createSelectorDialog(300, 60, material -> ctx.put("chosen", material), null,
                            MaterialLibrary.get("fire:flame").getResourcePath()).show(mui);
                })
                .frames(20).screenshot("choosing")
                .step("none is broken", ctx -> {
                    for (var group : MaterialLibrary.materials().keySet()) {
                        for (var name : MaterialLibrary.materials().get(group).keySet()) {
                            IMaterial link = MaterialLibrary.get(group + ":" + name);
                            ctx.check(group + ":" + name, link.preview() != null && MaterialResource.INSTANCE.getResourceInstance()
                                    .getResource(new BuiltinPath(group + ":" + name)) != null);
                        }
                    }
                })
                .teardown("close the editor", ctx -> ctx.mc().setScreen(null));
    }

    private static FXEditor editor(TestContext ctx) {
        return ctx.query().type(FXEditor.class).one().as(FXEditor.class);
    }

    private static ResourceProviderContainer<?> panel(TestContext ctx) {
        return ctx.query().type(ResourceProviderContainer.class).visible().list().stream().map(found -> (ResourceProviderContainer<?>) found.element())
                .filter(found -> found.resourceProvider.getName().equals("magic")).findFirst().orElseThrow();
    }

    @SuppressWarnings("unchecked")
    private static ResourceContainer<IMaterial> materials(TestContext ctx) {
        var panels = ctx.query().type(ResourceContainer.class).visible().list();
        ctx.require("the panel", !panels.isEmpty());
        return (ResourceContainer<IMaterial>) panels.getFirst().element();
    }
}
