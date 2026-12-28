package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.configurator.ui.SelectorConfigurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ValueConfigurator;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.GraphEditorView;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.node.ContextNodeElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshDataConfigurator;
import com.lowdragmc.photon.client.vfx.data.SourceValue;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.data.volume.FileVolumeSource;
import com.lowdragmc.photon.client.vfx.data.volume.VolumeValue;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.PositionMeshBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VectorFieldBlock;
import com.lowdragmc.photon.client.vfx.graph.gui.VFXGraphView;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import java.util.Comparator;
import net.minecraft.resources.ResourceLocation;

/** Meshes and volumes are chosen on the node that uses them. */
@LDLRegisterClient(name = "vfx_editor_sources", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxEditorSourcesScenario implements UIScenario {
    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.openModularUI("a graph with a mesh and a volume", ctx -> {
                    var graph = new VFXGraph(false);
                    var system = new VfxGraphs(graph).rate(200).start(SetAttributeBlock.Lifetime.class, 1f)
                            .start(SetAttributeBlock.Size.class, 0.05f);
                    ctx.put("on mesh", graph.addBlock(system.initialize, PositionMeshBlock.class));
                    ctx.put("in field", system.each(VectorFieldBlock.class));
                    graph.arrange();
                    var view = new GraphEditorView(VFXGraphResource.INSTANCE.getGraphViewFactory());
                    view.layout(layout -> layout.widthPercent(100).heightPercent(100));
                    view.loadGraph(graph, tag -> ctx.put("saved", tag));
                    ctx.put("view", view);
                    return new ModularUI(UI.of(view));
                })
                .awaitScreen(ModularUIScreen.class)
                .awaitModularUI()
                .frames(5)
                .step("fit it in", ctx -> view(ctx).fitGraphChildren())
                .ticks(20)
                .screenshot("as made")
                .step("nothing covers anything", ctx -> {
                    var contexts = ctx.query().type(ContextNodeElement.class).list().stream().map(match -> match.element())
                            .sorted(Comparator.comparingDouble(element -> element.getPositionY())).toList();
                    ctx.check("nothing sticks out", contexts.stream().allMatch(context -> lowest(context) <= context.getPositionY()
                            + context.getSizeHeight() + 0.5f));
                    for (int i = 1; i < contexts.size(); i++) {
                        float end = contexts.get(i - 1).getPositionY() + contexts.get(i - 1).getSizeHeight();
                        ctx.check("the one below", contexts.get(i).getPositionY() >= end, ">= " + end, contexts.get(i).getPositionY());
                    }
                })
                .step("show the mesh", ctx -> view(ctx).reveal(ctx.<AbstractNodeModel>get("on mesh")))
                .frames(10)
                .screenshot("mesh")
                .step("choose another", ctx -> {
                    var rows = ctx.query().type(MeshDataConfigurator.class).list();
                    ctx.require("a row for it", !rows.isEmpty());
                    var row = (MeshDataConfigurator) rows.getFirst().element();
                    drop(row, new MeshData(new ObjModelSource(ResourceLocation.parse("photon:models/sphere.obj"))));
                })
                .ticks(20)
                .screenshot("another mesh")
                .step("the graph has it", ctx -> {
                    var value = value(ctx, "on mesh", "mesh");
                    ctx.check("a sphere", value instanceof MeshValue mesh && mesh.source() instanceof ObjModelSource, "obj", describe(value));
                    ctx.check("and plays", preview(ctx) > 20, "> 20", preview(ctx));
                })
                .step("show the volume", ctx -> view(ctx).reveal(ctx.<AbstractNodeModel>get("in field")))
                .frames(10)
                .screenshot("volume")
                .step("take a file", ctx -> {
                    var rows = ctx.query().type(SelectorConfigurator.class)
                            .where(row -> "mesh_distance".equals(((SelectorConfigurator<?>) row).selector.getValue())).list();
                    ctx.require("a row for its kind", !rows.isEmpty());
                    choose((SelectorConfigurator<?>) rows.getFirst().element(), "volume_file");
                })
                .ticks(20)
                .screenshot("volume from a file")
                .step("the graph has that", ctx -> {
                    var value = value(ctx, "in field", "volume");
                    ctx.check("a file", value instanceof VolumeValue volume && volume.source() instanceof FileVolumeSource, "file", describe(value));
                    ctx.check("and plays", preview(ctx) > 20, "> 20", preview(ctx));
                })
                .teardown("close it", ctx -> ctx.mc().setScreen(null));
    }

    private static float lowest(UIElement element) {
        float lowest = element.getPositionY() + element.getSizeHeight();
        for (var child : element.getChildren()) {
            if (child.isDisplayed() && child.isVisible()) lowest = Math.max(lowest, lowest(child));
        }
        return lowest;
    }

    private static void drop(MeshDataConfigurator row, MeshData mesh) {
        try {
            var drop = ValueConfigurator.class.getDeclaredMethod("onDropObject", Object.class);
            drop.setAccessible(true);
            drop.invoke(row, mesh);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private static void choose(SelectorConfigurator<?> row, String name) {
        ((SelectorConfigurator<String>) row).selector.setSelected(name);
    }

    private static String describe(Object value) {
        return value instanceof SourceValue<?> source ? source.tag().toString() : String.valueOf(value);
    }

    private static Object value(TestContext ctx, String node, String port) {
        var uid = ctx.<NodeModel>get(node).getUid();
        var model = (NodeModel) view(ctx).getGraph().graphModel.getModel(uid);
        return model.getInputsById().get(port).getEmbeddedValue().getValue();
    }

    private static int preview(TestContext ctx) {
        var emitter = view(ctx).getPreviewTool().emitter();
        return emitter == null || emitter.instance() == null ? -1 : emitter.instance().alive();
    }

    private static VFXGraphView view(TestContext ctx) {
        return (VFXGraphView) ctx.<GraphEditorView>get("view").getCurrentView();
    }
}
