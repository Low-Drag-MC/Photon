package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.editor.resource.ResourceInstance;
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
import com.lowdragmc.photon.client.vfx.graph.gui.VFXGraphView;
import com.lowdragmc.photon.client.vfx.runtime.VFXProgram;
import com.lowdragmc.photon.gui.editor.FXEditor;
import com.lowdragmc.photon.gui.editor.FXProject;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

/** A graph of the library is read and built beside the game when it is opened. Says how long the editor stands still, for the first time and again. */
@LDLRegisterClient(name = "vfx_opening", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxOpeningScenario implements UIScenario {
    private static final List<Double> FRAMES = new ArrayList<>();
    private static boolean listening;
    private static long began;

    @Override
    public void configure(ScenarioOptions options) {
        options.scenarioTimeoutMs(300_000).defaultTimeoutMs(60_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("listen", ctx -> {
                    if (!listening) NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Pre.class, event -> {
                        long now = System.nanoTime();
                        FRAMES.add((now - began) / 1e6);
                        began = now;
                    });
                    listening = true;
                    VFXProgram.setWaiting(false);
                    LightTestConfig.set(ctx.mc().options.framerateLimit(), 260);
                    LightTestConfig.set(ctx.mc().options.enableVsync(), false);
                })
                .openModularUI("photon editor", ctx -> new ModularUI(UI.of(EditorWindow.open(FXEditor.WINDOW_ID, FXEditor::new).setId("fx_editor")))
                        .shouldCloseOnEsc(false).shouldCloseOnKeyInventory(false))
                .awaitScreen(ModularUIScreen.class).awaitModularUI()
                .waitUntil("the editor is laid out", ctx -> !ctx.query().type(FXEditor.class).list().isEmpty())
                .step("an empty project", ctx -> editor(ctx).loadProject(FXProject.TYPE.newEmptyProject(), null))
                .waitUntil("its resources", ctx -> editor(ctx).resourceView.getResources().containsKey(VFXGraphResource.INSTANCE));
        for (var name : System.getProperty("photon.vfx.presets", "fountain,water_slash").split(",")) {
            for (var time : List.of("first", "again")) {
                s.step("the list", ctx -> {
                            EditorViews.show(editor(ctx).resourceView);
                            editor(ctx).resourceView.selectResourceInstance(VFXGraphResource.INSTANCE);
                        })
                        .frames(20)
                        .step("its page", ctx -> container(ctx).selectProvider(entry(name).provider()))
                        .frames(40)
                        .step("open it", ctx -> {
                            FRAMES.clear();
                            began = System.nanoTime();
                            ctx.put("began", began);
                            panel(ctx, name).editResource(entry(name).path());
                            ctx.check("nobody has waited for it", view(ctx) == null);
                            panel(ctx, name).editResource(entry(name).path());
                        })
                        .waitUntil("it plays", ctx -> view(ctx) != null && view(ctx).getPreviewTool().instance() != null)
                        .step("for how long", ctx -> ctx.log("%s %s: plays after %.0f ms".formatted(name, time, (System.nanoTime() - ctx.<Long>get("began")) / 1e6)))
                        .ticks(20)
                        .step("that was it", ctx -> {
                            var frames = List.copyOf(FRAMES);
                            var slow = frames.stream().filter(each -> each > 33).toList();
                            ctx.log("%s %s: longest %.0f ms, %d frames over 33 ms, %.0f ms in all: %s".formatted(name, time, frames.stream().mapToDouble(each -> each).max().orElse(0),
                                    slow.size(), slow.stream().mapToDouble(each -> each).sum(), slow.stream().map(each -> "%.0f".formatted(each)).toList()));
                        })
                        .step("as it was saved", ctx -> {
                            ctx.check("one editor", ctx.query().type(GraphEditorView.class).list().size() == 1);
                            ctx.check("nothing has changed", !editing(ctx).saveButton.isActive());
                            ctx.check("there is nothing to undo", view(ctx).getHistoryStack().getUndoStack().size() == 1);
                            ctx.check("without problems", view(ctx).getPreviewTool().getShown().program().problems().isEmpty());
                            panel(ctx, name).editResource(entry(name).path());
                        })
                        .frames(20)
                        .step("open it once more", ctx -> ctx.check("still one editor", ctx.query().type(GraphEditorView.class).list().size() == 1))
                        .step("close it", ctx -> ctx.query().type(GraphEditorView.class).list().forEach(found -> found.element().removeSelf()))
                        .frames(20);
            }
        }
        s.teardown("as before", ctx -> {
            VFXProgram.setWaiting(true);
            LightTestConfig.restore();
            ctx.mc().setScreen(null);
        });
    }

    private static ResourceInstance.ResourceEntry<CompoundTag> entry(String name) {
        return VFXGraphResource.INSTANCE.getResourceInstance().listAllResourceEntries().stream()
                .filter(entry -> entry.path().getResourceName().endsWith(":" + name) || entry.path().getResourceName().equals(name)).findFirst().orElseThrow();
    }

    private static FXEditor editor(TestContext ctx) {
        return ctx.query().type(FXEditor.class).one().as(FXEditor.class);
    }

    private static GraphEditorView editing(TestContext ctx) {
        return ctx.query().type(GraphEditorView.class).one().as(GraphEditorView.class);
    }

    private static VFXGraphView view(TestContext ctx) {
        return !ctx.query().type(GraphEditorView.class).list().isEmpty() && editing(ctx).getCurrentView() instanceof VFXGraphView view ? view : null;
    }

    @SuppressWarnings("unchecked")
    private static ResourceContainer<CompoundTag> container(TestContext ctx) {
        return (ResourceContainer<CompoundTag>) ctx.query().type(ResourceContainer.class).visible().list().getFirst().element();
    }

    private static ResourceProviderContainer<?> panel(TestContext ctx, String name) {
        return ctx.query().type(ResourceProviderContainer.class).visible().list().stream().map(found -> (ResourceProviderContainer<?>) found.element())
                .filter(found -> found.resourceProvider == entry(name).provider()).findFirst().orElseThrow();
    }
}
