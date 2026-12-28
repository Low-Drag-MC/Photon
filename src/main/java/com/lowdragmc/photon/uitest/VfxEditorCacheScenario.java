package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.LDLib2;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.editor.resource.IResourceProvider;
import com.lowdragmc.lowdraglib2.editor.ui.EditorWindow;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Toggle;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.CacheSetting;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.vfx.cache.CacheFile;
import com.lowdragmc.photon.client.vfx.cache.CacheLibrary;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.gui.editor.FXEditor;
import com.lowdragmc.photon.gui.editor.FXProject;
import com.lowdragmc.photon.gui.editor.bake.CacheDialog;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import java.io.File;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import static com.lowdragmc.photon.uitest.VfxEditing.*;

/** The particles of an emitter recorded from its settings, and shown from then on. */
@LDLRegisterClient(name = "vfx_editor_cache", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxEditorCacheScenario implements UIScenario {
    private static final String GRAPH = "uitest_cached_fountain";
    private static final ResourceLocation LOCATION = LDLib2.id("vfx_cache/uitest_fountain" + CacheFile.SUFFIX);

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "bake", "editor").requiresWorld(true).scenarioTimeoutMs(120_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("nothing left over", ctx -> clean())
                .openModularUI("photon editor", ctx -> new ModularUI(UI.of(EditorWindow.open(FXEditor.WINDOW_ID, FXEditor::new).setId("fx_editor")))
                        .shouldCloseOnEsc(false).shouldCloseOnKeyInventory(false))
                .awaitScreen(ModularUIScreen.class)
                .awaitModularUI()
                .waitUntil("the editor is laid out", ctx -> !ctx.query().type(FXEditor.class).list().isEmpty())
                .step("a fountain", ctx -> {
                    var emitter = VfxTest.emitter(fountain(3));
                    emitter.setName("Fountain");
                    emitter.getConfig().setDuration(30);
                    var project = new FXProject();
                    project.getFx().getFxData().objects().add(emitter);
                    KilaUiTestKit.editor(ctx).loadProject(project, null);
                    ctx.put("emitter", emitter);
                    VfxTest.watchGl();
                })
                .frames(20)
                .step("select it", ctx -> KilaUiTestKit.editor(ctx).inspectorView.inspect(ctx.<VFXEmitter>get("emitter"), null, null))
                .frames(10);
        KilaUiTestKit.clickOn(s, "switch on the cache", ctx -> {
            var group = KilaUiTestKit.label(ctx, I18n.get("VFXConfig.cache")).getFirstAncestorOfType(ConfiguratorGroup.class);
            return ctx.query().type(Toggle.class).where(toggle -> toggle.getFirstAncestorOfType(ConfiguratorGroup.class) == group).list().getFirst().element();
        });
        s.frames(5).step("there is none yet", ctx -> {
                    ctx.check("it says so", KilaUiTestKit.label(ctx, I18n.get("photon.vfx.cache.none")) != null);
                    translated(ctx);
                })
                .screenshot("settings");
        KilaUiTestKit.clickOn(s, "record", ctx -> KilaUiTestKit.label(ctx, I18n.get("photon.vfx.cache.record")));
        s.frames(5).step("a dialog", ctx -> ctx.check("it is there", !ctx.query().type(CacheDialog.class).list().isEmpty()));
        type(s, "photon.vfx.cache.name", "uitest fountain");
        s.step("the dialog", VfxEditing::translated)
                .screenshot("dialog")
                .click("record", ctx -> last(ctx, text("photon.vfx.cache.start_recording")), 0)
                .timeoutMs(20_000)
                .waitUntil("it is done", ctx -> !dialog(ctx).isRecording())
                .ticks(3)
                .screenshot("recorded")
                .step("the emitter shows it", ctx -> {
                    ctx.check("there is a file", file().exists());
                    ctx.check("it is told of", LOCATION.equals(setting(ctx).getFile()) && setting(ctx).isEnable(), LOCATION, setting(ctx).getFile());
                    var loaded = CacheLibrary.INSTANCE.get(LOCATION);
                    ctx.require("it can be read", loaded != null);
                    // as long as the emitter takes to begin again
                    ctx.check("a loop of its length", loaded.cache().loops() && loaded.cache().duration() == 1.5f, 1.5, loaded.cache().duration());
                    ctx.check("without a mistake", VfxTest.glError() == 0, 0, VfxTest.glError());
                    ctx.put("written", file().lastModified());
                })
                .click("record again", ctx -> last(ctx, text("photon.vfx.cache.start_recording")), 0)
                .frames(5)
                .click("but do not replace it", ctx -> last(ctx, text("ldlib.gui.tips.reject")), 0)
                .ticks(5)
                .step("it is still there", ctx -> ctx.check("as it was", ctx.<Long>get("written") == file().lastModified() && !dialog(ctx).isRecording()));
        type(s, "photon.vfx.cache.length", "6000");
        s.click("record once more", ctx -> last(ctx, text("photon.vfx.cache.start_recording")), 0)
                .frames(5)
                .click("and replace it", ctx -> last(ctx, text("ldlib.gui.tips.confirm")), 0)
                .ticks(5)
                .screenshot("recording")
                .click("no, stop", ctx -> last(ctx, text("photon.vfx.cache.stop_recording")), 0)
                .ticks(2)
                .step("stopped", ctx -> ctx.check("the old one is there", ctx.<Long>get("written") == file().lastModified() && !dialog(ctx).isRecording()))
                .click("close it", ctx -> last(ctx, text("photon.vfx.cache.close")), 0)
                .frames(10)
                .step("in the settings", ctx -> {
                    ctx.check("no dialog", ctx.query().type(CacheDialog.class).list().isEmpty());
                    translated(ctx);
                    ctx.check("what it is", says(ctx, I18n.get("photon.vfx.cache.facts.loop", "1.5", "30", "", "").split(",")[0]));
                    ctx.check("it is as the graph is", !says(ctx, I18n.get("photon.vfx.cache.outdated")));
                    ctx.check("played in the preview", ctx.<VFXEmitter>get("emitter").instance() != null && ctx.<VFXEmitter>get("emitter").instance().cache() != null);
                })
                .screenshot("shown")
                .step("change the graph", ctx -> fountain(5))
                .ticks(5)
                .step("it is another one", ctx -> ctx.check("it says so", says(ctx, I18n.get("photon.vfx.cache.outdated"))))
                .screenshot("outdated")
                .step("undo", ctx -> KilaUiTestKit.editor(ctx).historyView.undo())
                .frames(5)
                .step("as before", ctx -> {
                    ctx.check("no cache", !LOCATION.equals(setting(ctx).getFile()), "none", setting(ctx).getFile());
                    KilaUiTestKit.editor(ctx).historyView.redo();
                })
                .frames(5)
                .step("redone", ctx -> ctx.check("the cache", setting(ctx).isEnable() && LOCATION.equals(setting(ctx).getFile()), LOCATION, setting(ctx).getFile()))
                .step("no mistakes", ctx -> ctx.check("in OpenGL", VfxTest.glError() == 0, 0, VfxTest.glError()))
                .teardown("close the project", ctx -> {
                    KilaUiTestKit.editor(ctx).closeCurrentProject(false, null);
                    VfxTest.unwatchGl();
                    VfxTest.clean();
                    clean();
                });
    }

    /** Saved as a file: what ships with the game does not count as changed. */
    private static IResourcePath fountain(float up) {
        var graph = new VFXGraph(false);
        new VfxGraphs(graph).capacity(500).rate(200).start(SetAttributeBlock.Lifetime.class, 1f).start(SetAttributeBlock.Size.class, 0.2f)
                .startBetween(SetAttributeBlock.Velocity.class, new Vector3f(-1, up, -1), new Vector3f(1, up, 1));
        var path = library().createSubPath(GRAPH);
        library().addResource(path, VFXGraphResource.INSTANCE.serializeGraphResource(graph));
        return path;
    }

    private static IResourceProvider<CompoundTag> library() {
        return VFXGraphResource.INSTANCE.getResourceInstance().listWritableProviders().getFirst();
    }

    private static void type(ScenarioBuilder s, String label, String value) {
        s.click(text(label), ctx -> field(ctx, label), 0)
                .key(GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_CONTROL)
                .type(value)
                .key(GLFW.GLFW_KEY_ENTER)
                .ticks(2);
    }

    private static boolean says(TestContext ctx, String part) {
        return !ctx.query().withTextContaining(part).visible().list().isEmpty();
    }

    private static CacheDialog dialog(TestContext ctx) {
        return (CacheDialog) ctx.query().type(CacheDialog.class).list().getFirst().element();
    }

    private static CacheSetting setting(TestContext ctx) {
        return ctx.<VFXEmitter>get("emitter").getConfig().getCache();
    }

    private static File file() {
        return new File(LDLib2.getAssetsDir(), LOCATION.getNamespace() + "/" + LOCATION.getPath());
    }

    private static void clean() {
        file().delete();
        library().removeResource(library().createSubPath(GRAPH));
        CacheLibrary.INSTANCE.refresh(LOCATION);
    }
}
