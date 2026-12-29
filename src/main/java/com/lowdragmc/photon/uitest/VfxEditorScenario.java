package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.configurator.ui.HeaderConfigurator;
import com.lowdragmc.lowdraglib2.configurator.ui.SelectorConfigurator;
import com.lowdragmc.lowdraglib2.editor.ui.EditorWindow;
import com.lowdragmc.lowdraglib2.editor.ui.resource.ResourceContainer;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.GraphEditorView;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.GraphView;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXConfig;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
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
import java.util.stream.Stream;
import org.lwjgl.glfw.GLFW;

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
                    var view = ctx.<GraphEditorView>get("view").getCurrentView();
                    var contexts = view.getGraph().graphModel.getNodeModels().stream().filter(ContextNodeModel.class::isInstance).map(ContextNodeModel.class::cast).toList();
                    var blocks = contexts.stream().flatMap(context -> context.getBlocks().stream()).toList();
                    ctx.check("contexts", contexts.size() == 4, 4, contexts.size());
                    ctx.check("blocks", blocks.size() == 6, 6, blocks.size());
                    ctx.check("all shown", Stream.concat(contexts.stream(), blocks.stream()).allMatch(node -> view.getModelElement(node) != null));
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
                .click("where to search", ctx -> ctx.query().type(ResourceContainer.class).visible().list().getFirst().as(ResourceContainer.class)
                        .getSelectedProviderContainer().searchField, 0)
                .type("guardian")
                .key(GLFW.GLFW_KEY_ENTER)
                .frames(5)
                .screenshot("found on another page");
        VfxEditing.twice(s, "one Photon brings along", ctx -> ctx.query().where(element -> element instanceof TextElement text
                && text.getText().getString().equalsIgnoreCase("guardian")).visible().list().getLast().element());
        s.ticks(20)
                .screenshot("opened")
                .step("it can only be looked at", ctx -> {
                    var view = opened(ctx);
                    ctx.check("read only", view.isReadOnly());
                    ctx.check("nothing to switch it off with", ctx.query().withClass(VfxEditing.EYE).list().isEmpty());
                    view.reveal(output(view));
                })
                .frames(5)
                .screenshot("looked at")
                .step("not even its values", ctx -> {
                    var rows = ctx.query().type(Configurator.class).where(row -> row.getFirstAncestorOfType(VFXGraphView.class) != null).list();
                    ctx.check("there are some", rows.size() > 3, "> 3", rows.size());
                    var active = rows.stream().map(row -> (Configurator) row.element()).filter(row -> !(row instanceof ConfiguratorGroup) && row.isActiveInHierarchy()
                            && !row.inlineContainer.getChildren().isEmpty() && !(row instanceof HeaderConfigurator)).map(row -> row.label.getText().getString()).toList();
                    ctx.check("none can be changed", active.isEmpty(), "none", active);
                })
                .step("what one of its values is computed from", ctx -> {
                    var view = opened(ctx);
                    view.open(VFXOutline.of((VFXGraph) view.getGraph()).emitters().stream().flatMap(emitter -> emitter.sections().stream())
                            .flatMap(section -> section.getBlocks().stream()).filter(block -> block.getName().equals("Homeward")).findFirst().orElseThrow());
                })
                .ticks(10)
                .frames(3)
                .screenshot("computed")
                .step("open one that can be changed", ctx -> {
                    var view = new GraphEditorView(VFXGraphResource.INSTANCE.getGraphViewFactory());
                    view.loadGraph(VFXPresets.all().get("fire").get(), tag -> { });
                    ctx.put("view", view);
                    editor(ctx).placeView(view, () -> editor(ctx).centerWindow.getLeftTop());
                    EditorViews.show(view);
                })
                .ticks(20)
                .step("select the output", ctx -> {
                    var view = ctx.<GraphEditorView>get("view").getCurrentView();
                    view.reveal(output(view));
                })
                .frames(10)
                .screenshot("beside the scene")
                .teardown("close the editor", ctx -> ctx.mc().setScreen(null));
    }

    private static VFXGraphView opened(TestContext ctx) {
        return (VFXGraphView) ctx.query().type(VFXGraphView.class).visible().list().getLast().element();
    }

    private static AbstractNodeModel output(TestContext ctx) {
        return output(ctx.<GraphEditorView>get("view").getCurrentView());
    }

    private static AbstractNodeModel output(GraphView view) {
        return view.getGraph().graphModel.getNodeModels().stream()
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
