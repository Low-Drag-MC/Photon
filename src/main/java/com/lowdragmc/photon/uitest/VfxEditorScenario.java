package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.configurator.ui.SelectorConfigurator;
import com.lowdragmc.lowdraglib2.editor.ui.EditorWindow;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.GraphEditorView;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.node.BlockNodeElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.node.ContextNodeElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXConfig;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.gui.VFXGraphView;
import com.lowdragmc.photon.client.vfx.graph.gui.VFXPreviewTool;
import com.lowdragmc.photon.client.vfx.render.VFXOutputSetting;
import com.lowdragmc.photon.client.vfx.runtime.VFXPrograms;
import com.lowdragmc.photon.gui.editor.FXEditor;
import com.lowdragmc.photon.gui.editor.FXProject;
import com.lowdragmc.photon.gui.editor.OverriddenRow;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import com.mojang.blaze3d.platform.GlStateManager;
import java.util.Map;
import java.util.UUID;

/** The VFX graph in the real editor: the canvas, its library, and the inspector of the object playing it. */
@LDLRegisterClient(name = "vfx_editor", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxEditorScenario implements UIScenario {

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true).scenarioTimeoutMs(180_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.openModularUI("the default graph", ctx -> {
                    var view = new GraphEditorView(VFXGraphResource.INSTANCE.getGraphViewFactory());
                    view.layout(layout -> layout.widthPercent(100).heightPercent(100));
                    view.loadGraph(new VFXGraph(), tag -> ctx.put("saved", tag));
                    ctx.put("view", view);
                    return new ModularUI(UI.of(view));
                })
                .awaitScreen(ModularUIScreen.class)
                .awaitModularUI()
                .frames(5)
                .step("fit it in", ctx -> ctx.<GraphEditorView>get("view").getCurrentView().fitGraphChildren())
                .ticks(40)
                .screenshot("graph")
                .step("the graph plays beside the canvas", ctx -> {
                    var emitter = preview(ctx).emitter();
                    int alive = emitter == null || emitter.instance() == null ? -1 : emitter.instance().alive();
                    ctx.check("particles in the preview", alive > 5, "> 5", alive);
                })
                .step("every context and block is there", ctx -> {
                    int contexts = ctx.query().type(ContextNodeElement.class).list().size();
                    int blocks = ctx.query().type(BlockNodeElement.class).list().size();
                    ctx.check("contexts", contexts == 4, 4, contexts);
                    ctx.check("blocks", blocks == 5, 5, blocks);
                })
                .step("select the output", ctx -> {
                    var graph = ctx.<GraphEditorView>get("view").getCurrentView();
                    graph.reveal(output(ctx));
                })
                .frames(10)
                .screenshot("look")
                .step("have it add its light", ctx -> blend(ctx).selector.setSelected(MaterialSetting.BlendChoice.ADDITIVE))
                .ticks(10)
                .step("the graph keeps that", ctx -> {
                    var look = ((OutputContext) VFXContext.of(output(ctx))).look();
                    ctx.check("in its output", additive(look.source()), "additive", look.tag());
                    ctx.check("and the preview shows it", preview(ctx).emitter().draws().getFirst().renderer().getMaterials()
                            .getFirst().getEffectiveBlendMode().getDstColorFactor() == GlStateManager.DestFactor.ONE);
                })
                .step("close it", ctx -> ctx.mc().setScreen(null))
                .openModularUI("photon editor", ctx -> new ModularUI(UI.of(
                        EditorWindow.open(FXEditor.WINDOW_ID, FXEditor::new).setId("fx_editor")))
                        .shouldCloseOnEsc(false).shouldCloseOnKeyInventory(false))
                .awaitScreen(ModularUIScreen.class)
                .awaitModularUI()
                .waitUntil("the editor is laid out", ctx -> !ctx.query().type(FXEditor.class).list().isEmpty())
                .step("open an empty project", ctx -> editor(ctx).loadProject(FXProject.TYPE.newEmptyProject(), null))
                .frames(5)
                .step("inspect an emitter", ctx -> editor(ctx).inspectorView.inspect(ctx.put("emitter", new VFXEmitter())))
                .frames(10)
                .screenshot("inspector")
                .step("nothing of its own yet", ctx -> {
                    ctx.check("no settings", outputs(ctx).isEmpty(), 0, outputs(ctx).size());
                    blend(ctx).selector.setSelected(MaterialSetting.BlendChoice.ADDITIVE);
                })
                .frames(10)
                .screenshot("own look")
                .step("then it has", ctx -> {
                    ctx.check("one", outputs(ctx).size() == 1 && additive(outputs(ctx).values().iterator().next()), 1, outputs(ctx).size());
                    var look = VFXPrograms.get(VFXConfig.defaultGraph()).program().systems().getFirst().system().outputs().getFirst().look();
                    ctx.check("and the graph has not changed", !additive(look.source()));
                })
                .step("find the button that takes it back", ctx -> {
                    var button = ctx.query().withClass(OverriddenRow.RESET_CLASS).visible().list().getFirst().element();
                    ctx.put("button", new float[]{button.getPositionX() + button.getSizeWidth() / 2, button.getPositionY() + button.getSizeHeight() / 2});
                })
                .clickAt("take it back", ctx -> ctx.get("button"), 0)
                .frames(5)
                .step("until it takes the graph's again", ctx -> {
                    ctx.check("none left", outputs(ctx).isEmpty(), 0, outputs(ctx).size());
                    ctx.check("and the row shows that", !MaterialSetting.BlendChoice.ADDITIVE.equals(blend(ctx).selector.getValue()));
                })
                .step("show the graph library", ctx -> {
                    EditorViews.show(editor(ctx).resourceView);
                    editor(ctx).resourceView.selectResourceInstance(VFXGraphResource.INSTANCE);
                })
                .frames(5)
                .screenshot("library")
                .teardown("close the editor", ctx -> ctx.mc().setScreen(null));
    }

    private static AbstractNodeModel output(TestContext ctx) {
        return ctx.<GraphEditorView>get("view").getCurrentView().getGraph().graphModel.getNodeModels().stream()
                .filter(node -> VFXContext.of(node) instanceof OutputContext).findFirst().orElseThrow();
    }

    @SuppressWarnings("unchecked")
    private static SelectorConfigurator<MaterialSetting.BlendChoice> blend(TestContext ctx) {
        return (SelectorConfigurator<MaterialSetting.BlendChoice>) ctx.query().type(SelectorConfigurator.class)
                .where(row -> ((SelectorConfigurator<?>) row).selector.getValue() instanceof MaterialSetting.BlendChoice)
                .list().getFirst().element();
    }

    private static boolean additive(VFXOutputSetting setting) {
        return setting.getMaterials().getFirst().getEffectiveBlendMode().getDstColorFactor() == GlStateManager.DestFactor.ONE;
    }

    private static Map<UUID, VFXOutputSetting> outputs(TestContext ctx) {
        return ctx.<VFXEmitter>get("emitter").getConfig().getOutputs();
    }

    private static VFXPreviewTool preview(TestContext ctx) {
        return ((VFXGraphView) ctx.<GraphEditorView>get("view").getCurrentView()).getPreviewTool();
    }

    private static FXEditor editor(TestContext ctx) {
        return ctx.query().type(FXEditor.class).one().as(FXEditor.class);
    }
}
