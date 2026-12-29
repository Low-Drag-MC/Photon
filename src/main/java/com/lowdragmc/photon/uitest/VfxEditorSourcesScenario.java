package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.configurator.ui.ArrayConfiguratorGroup;
import com.lowdragmc.lowdraglib2.configurator.ui.RegistrySearchComponent;
import com.lowdragmc.lowdraglib2.configurator.ui.SelectorConfigurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ValueConfigurator;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.GraphEditorView;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.EntityModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshDataConfigurator;
import com.lowdragmc.photon.client.vfx.data.ListValue;
import com.lowdragmc.photon.client.vfx.data.SourceValue;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.data.volume.FileVolumeSource;
import com.lowdragmc.photon.client.vfx.data.volume.VolumeValue;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.PositionMeshBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VectorFieldBlock;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.gui.VFXGraphView;
import com.lowdragmc.photon.client.vfx.graph.operator.ListItemNode;
import com.lowdragmc.photon.client.vfx.render.OutputLook;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import org.joml.Vector4f;

/** Meshes and volumes are chosen on the node that uses them. */
@LDLRegisterClient(name = "vfx_editor_sources", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxEditorSourcesScenario implements UIScenario {
    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true);
    }

    @SuppressWarnings("unchecked")
    @Override
    public void define(ScenarioBuilder s) {
        s.openModularUI("a graph with a mesh and a volume", ctx -> {
                    var graph = new VFXGraph(false);
                    var system = new VfxGraphs(graph).rate(200).start(SetAttributeBlock.Lifetime.class, 1f)
                            .start(SetAttributeBlock.Size.class, 0.05f);
                    ctx.put("on mesh", graph.addBlock(system.initialize, PositionMeshBlock.class));
                    ctx.put("in field", system.each(VectorFieldBlock.class));
                    var item = graph.addNode(ListItemNode.class, 0, 0);
                    graph.connect(item, "vector", graph.addBlock(system.initialize, SetAttributeBlock.Position.class), "value");
                    ctx.put("item", item);
                    ctx.put("output", system.output);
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
                .step("unfold it on its card", ctx -> {
                    view(ctx).setUnfolded(ctx.get("on mesh"), true);
                    view(ctx).rebuildGraphUI();
                    view(ctx).reveal(ctx.<AbstractNodeModel>get("on mesh"));
                })
                .frames(10)
                .step("a cube, by one of its rows", ctx -> {
                    var rows = meshes(ctx);
                    ctx.require("on the card and in the inspector: " + rows.size(), rows.size() == 2);
                    drop(rows.getFirst(), new MeshData(new ObjModelSource(ResourceLocation.parse("photon:models/cube.obj"))));
                })
                .ticks(5)
                .step("is in both", ctx -> {
                    ctx.check("in the graph", describe(value(ctx, "on mesh", "mesh")).contains("cube.obj"), "cube", describe(value(ctx, "on mesh", "mesh")));
                    for (var row : meshes(ctx)) ctx.check("shown", shows(row, "cube.obj"), "cube", source(row));
                })
                .step("a sphere, by the other", ctx -> drop(meshes(ctx).getLast(), new MeshData(new ObjModelSource(ResourceLocation.parse("photon:models/sphere.obj")))))
                .ticks(5)
                .step("is in both too", ctx -> {
                    for (var row : meshes(ctx)) ctx.check("shown", shows(row, "sphere.obj"), "sphere", source(row));
                })
                .screenshot("in both")
                .step("fold it again", ctx -> {
                    view(ctx).setUnfolded(ctx.get("on mesh"), false);
                    view(ctx).rebuildGraphUI();
                    view(ctx).reveal(ctx.<AbstractNodeModel>get("on mesh"));
                })
                .frames(10)
                .step("a creature instead", ctx -> {
                    var kinds = ctx.query().type(SelectorConfigurator.class)
                            .where(row -> "obj_model".equals(((SelectorConfigurator<?>) row).selector.getValue())).list();
                    ctx.require("a row for the kind of mesh", !kinds.isEmpty());
                    choose((SelectorConfigurator<?>) kinds.getFirst().element(), "entity_model");
                })
                .ticks(20)
                .screenshot("a creature")
                .step("the one with the effect, and a player for now", ctx -> {
                    var value = value(ctx, "on mesh", "mesh");
                    ctx.check("a player", value instanceof MeshValue mesh && mesh.source().asEntityModel() instanceof EntityModelSource entity
                            && entity.whose() == EntityModelSource.Whose.Owner, "owner", describe(value));
                    ctx.check("and plays", preview(ctx) > 20, "> 20", preview(ctx));
                    var type = (RegistrySearchComponent<EntityType<?>>) ctx.query().type(RegistrySearchComponent.EntityType.class).list().getFirst().element();
                    type.searchComponent.setSelected(EntityType.CREEPER, true);
                })
                .ticks(20)
                .screenshot("a creeper")
                .step("the graph has that kind", ctx -> {
                    var value = value(ctx, "on mesh", "mesh");
                    ctx.check("a creeper", describe(value).contains("minecraft:creeper"), "creeper", describe(value));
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
                .step("show how it is drawn", ctx -> view(ctx).reveal(ctx.<AbstractNodeModel>get("output")))
                .frames(10)
                .step("change that elsewhere", ctx -> view(ctx).edit(() -> {
                    var look = OutputLook.defaultValue().copy();
                    look.setOrderInLayer(7);
                    VFXGraph.setOption(ctx.<NodeModel>get("output"), OutputContext.LOOK, new OutputLook(look));
                }))
                .ticks(5)
                .screenshot("how it is drawn")
                .step("its rows follow", ctx -> {
                    var order = VfxEditing.field(ctx, "photon.emitter.config.renderer.orderInLayer").getText();
                    ctx.check("the order", order.equals("7"), 7, order);
                })
                .step("show the list", ctx -> view(ctx).reveal(ctx.<AbstractNodeModel>get("item")))
                .frames(10)
                .step("it is empty", ctx -> ctx.check("no items", ListValue.EMPTY.equals(value(ctx, "item", "list")), ListValue.EMPTY, value(ctx, "item", "list")))
                .click("add an item", ctx -> rows(ctx).addButton, 0)
                .frames(5)
                .click("and another", ctx -> rows(ctx).addButton, 0)
                .frames(5)
                .step("change the second", ctx -> {
                    var fields = ctx.query().type(TextField.class).where(rows(ctx)::isAncestorOf).list();
                    ctx.require("four numbers each", fields.size() == 8);
                    ((TextField) fields.get(5).element()).setText("2.5");
                })
                .ticks(20)
                .screenshot("a list")
                .step("the graph has them", ctx -> {
                    var wanted = new ListValue(List.of(new Vector4f(), new Vector4f(0, 2.5f, 0, 1)));
                    ctx.check("two", wanted.equals(value(ctx, "item", "list")), wanted, value(ctx, "item", "list"));
                    ctx.check("and plays", preview(ctx) > 20, "> 20", preview(ctx));
                    var shown = ctx.query().type(ArrayConfiguratorGroup.class).list();
                    ctx.check("on the node and in the inspector", shown.size() == 2, 2, shown.size());
                    for (var rows : shown) {
                        var fields = ctx.query().type(TextField.class).where(((ArrayConfiguratorGroup<?>) rows.element())::isAncestorOf).list();
                        ctx.check("both show them", fields.size() == 8 && ((TextField) fields.get(5).element()).getText().equals("2.5"), 8, fields.size());
                    }
                })
                .teardown("close it", ctx -> ctx.mc().setScreen(null));
    }

    @SuppressWarnings("unchecked")
    private static ArrayConfiguratorGroup<Vector4f> rows(TestContext ctx) {
        return (ArrayConfiguratorGroup<Vector4f>) ctx.query().type(ArrayConfiguratorGroup.class).list().getFirst().element();
    }

    private static List<MeshDataConfigurator> meshes(TestContext ctx) {
        return ctx.query().type(MeshDataConfigurator.class).list().stream().map(row -> (MeshDataConfigurator) row.element()).toList();
    }

    private static boolean shows(MeshDataConfigurator row, String model) {
        return source(row).contains(model);
    }

    private static String source(MeshDataConfigurator row) {
        return row.getValue() == null ? "" : row.getValue().getSource().serializeWrapper().toString();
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
