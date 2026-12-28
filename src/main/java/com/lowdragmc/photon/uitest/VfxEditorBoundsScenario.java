package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.editor.ui.EditorWindow;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXCull;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.gui.editor.FXEditor;
import com.lowdragmc.photon.gui.editor.FXProject;
import java.util.Objects;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3f;

/** The cull box of an effect recorded with the button in the inspector. */
@LDLRegisterClient(name = "vfx_editor_bounds", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxEditorBoundsScenario implements UIScenario {
    private static final AABB BLOCK = new AABB(-0.5, -0.5, -0.5, 0.5, 0.5, 0.5);

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon").requiresWorld(true);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("no shader pack", ctx -> LightTestConfig.selectShaderPack(null))
                .openModularUI("photon editor", ctx -> new ModularUI(UI.of(
                        EditorWindow.open(FXEditor.WINDOW_ID, FXEditor::new).setId("fx_editor")))
                        .shouldCloseOnEsc(false).shouldCloseOnKeyInventory(false))
                .awaitScreen(ModularUIScreen.class)
                .awaitModularUI()
                .waitUntil("the editor is laid out", ctx -> !ctx.query().type(FXEditor.class).list().isEmpty())
                .step("a fountain", ctx -> {
                    var emitter = VfxTest.emitter(VfxTest.graph("fountain", graph -> {
                        var system = graph.system().capacity(500);
                        system.spawn(SpawnRateBlock.class).input("rate", 200f);
                        system.start(SetAttributeBlock.Lifetime.class).input("value", 1f);
                        system.start(SetAttributeBlock.Size.class).input("value", 0.2f);
                        system.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-1, 3, -1), new Vector3f(1, 3, 1));
                        system.output(QuadOutputContext.class);
                    }));
                    emitter.setName("Fountain");
                    emitter.getConfig().setDuration(30);
                    emitter.getConfig().getCull().setEnable(true);
                    var project = new FXProject();
                    project.getFx().getFxData().objects().add(emitter);
                    var editor = KilaUiTestKit.editor(ctx);
                    editor.loadProject(project, null);
                    editor.sceneView.setCullBoxVisible(true);
                    ctx.put("editor", editor);
                    ctx.put("emitter", emitter);
                    var renderer = editor.sceneView.sceneEditor.scene.getRenderer();
                    if (renderer != null) renderer.setCameraLookAt(new Vector3f(0.5f, 2f, 0.5f), 9, 0.6, 0.45);
                })
                .frames(20)
                .step("select it", ctx -> {
                    var editor = KilaUiTestKit.editor(ctx);
                    editor.inspectorView.inspect(ctx.<VFXEmitter>get("emitter"), null, null);
                    editor.sceneView.fxObjectInfoView.inspect(ctx.<VFXEmitter>get("emitter"));
                })
                .frames(10)
                .screenshot("before");
        KilaUiTestKit.clickOn(s, "the settings of the box", ctx -> KilaUiTestKit.label(ctx, I18n.get("RendererSetting.cull")));
        s.frames(5);
        KilaUiTestKit.clickOn(s, "record", ctx -> button(ctx));
        s.step("it records", ctx -> ctx.check("recording", cull(ctx).isRecording())).ticks(15)
                .step("the button tells how long", ctx -> {
                    var stop = KilaUiTestKit.labelStarting(ctx, I18n.get("photon.vfx.config.cull.record.stop", "").substring(0, 2));
                    ctx.check("a button to stop", stop != null);
                    ctx.check("the box has grown", cull(ctx).getCullBox().getYsize() > 1.5, "> 1.5", cull(ctx).getCullBox());
                })
                .screenshot("recording")
                .timeoutMs(15_000)
                .waitUntil("it ends by itself", ctx -> !cull(ctx).isRecording())
                .frames(5)
                .screenshot("recorded")
                .step("around the fountain", ctx -> {
                    var box = cull(ctx).getCullBox();
                    ctx.check("as high as it flies", box.maxY > 3 && box.maxY < 3.7, "3 to 3.7", box);
                    ctx.check("as wide", box.maxX > 1 && box.maxX < 1.5 && box.minX < -1 && box.minX > -1.5, "1 to 1.5", box);
                    ctx.check("one can record again", button(ctx) != null);
                    ctx.put("box", box);
                    KilaUiTestKit.editor(ctx).historyView.undo();
                })
                .frames(5)
                .step("undone", ctx -> {
                    ctx.check("the old box", cull(ctx).getCullBox().equals(BLOCK), BLOCK, cull(ctx).getCullBox());
                    KilaUiTestKit.editor(ctx).historyView.redo();
                })
                .frames(5)
                .step("and redone", ctx -> ctx.check("the new one", cull(ctx).getCullBox().equals(ctx.get("box")), ctx.get("box"), cull(ctx).getCullBox()));
        s.teardown("close the project", ctx -> {
            FXEditor editor = ctx.get("editor");
            if (editor != null) editor.closeCurrentProject(false, null);
            VfxTest.clean();
            LightTestConfig.restore();
        });
    }

    private static UIElement button(TestContext ctx) {
        return KilaUiTestKit.label(ctx, I18n.get("photon.vfx.config.cull.record.start"));
    }

    private static VFXCull cull(TestContext ctx) {
        return Objects.requireNonNull(ctx.<VFXEmitter>get("emitter")).getConfig().getCull();
    }
}
