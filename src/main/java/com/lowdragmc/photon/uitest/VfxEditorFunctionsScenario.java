package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.editor.resource.IResourceProvider;
import com.lowdragmc.lowdraglib2.editor.ui.EditorWindow;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.graph.Graph;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.GraphEditorView;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.SpawnFlags;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.SubgraphNodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.shadergraph.PhotonShaderFunctionGraph;
import com.lowdragmc.photon.client.vfx.compiler.VFXCompiler;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.graph.VFXFunctionBuilder;
import com.lowdragmc.photon.client.vfx.graph.VFXFunctionGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.VFXTypes;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.operator.MeshPointNode;
import com.lowdragmc.photon.gui.editor.FXEditor;
import com.lowdragmc.photon.gui.editor.FXProject;
import com.lowdragmc.photon.gui.editor.resource.GraphLibrary;
import com.lowdragmc.photon.gui.editor.resource.VFXFunctionGraphResource;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2f;
import org.joml.Vector3f;

import static com.lowdragmc.photon.uitest.VfxEditing.SOURCE;
import static com.lowdragmc.photon.uitest.VfxEditing.UNDO;
import static com.lowdragmc.photon.uitest.VfxEditing.click;
import static com.lowdragmc.photon.uitest.VfxEditing.configurator;
import static com.lowdragmc.photon.uitest.VfxEditing.entry;
import static com.lowdragmc.photon.uitest.VfxEditing.equal;
import static com.lowdragmc.photon.uitest.VfxEditing.graph;
import static com.lowdragmc.photon.uitest.VfxEditing.inside;
import static com.lowdragmc.photon.uitest.VfxEditing.menu;
import static com.lowdragmc.photon.uitest.VfxEditing.select;
import static com.lowdragmc.photon.uitest.VfxEditing.text;
import static com.lowdragmc.photon.uitest.VfxEditing.twice;
import static com.lowdragmc.photon.uitest.VfxEditing.view;

/** Functions made, saved, changed and used by hand. */
@LDLRegisterClient(name = "vfx_editor_functions", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxEditorFunctionsScenario implements UIScenario {
    private static final List<IResourcePath> CIRCLE = List.of(library().createSubPath("uitest_circle_a"), library().createSubPath("uitest_circle_b"));
    private static final MeshValue SPHERE = new MeshValue(new ObjModelSource(ResourceLocation.parse("photon:models/sphere.obj")));

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true).scenarioTimeoutMs(120_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        // the whole editor: a graph finds functions in the libraries that it has open
        s.openModularUI("photon editor", ctx -> new ModularUI(UI.of(EditorWindow.open(FXEditor.WINDOW_ID, FXEditor::new).setId("fx_editor")))
                        .shouldCloseOnEsc(false).shouldCloseOnKeyInventory(false))
                .awaitScreen(ModularUIScreen.class)
                .awaitModularUI()
                .waitUntil("the editor is laid out", ctx -> !ctx.query().type(FXEditor.class).list().isEmpty())
                .step("a graph on a mesh", ctx -> {
                    KilaUiTestKit.editor(ctx).loadProject(new FXProject(), null);
                    var path = GraphLibrary.add(VFXGraphResource.INSTANCE.getResourceInstance().listWritableProviders().getFirst(), "uitest_functions", VFXGraphResource.INSTANCE.serializeGraphResource(onMesh()));
                    ctx.put("graph", path);
                    GraphLibrary.open(VFXGraphResource.INSTANCE, path, KilaUiTestKit.editor(ctx));
                })
                .ticks(20)
                .step("it is open", ctx -> ctx.put("view", ctx.query().type(GraphEditorView.class).visible().list().getLast().element()));
        made(s);
        published(s);
        changed(s);
        brought(s);
        shader(s);
        chosen(s);
        circle(s);
        s.teardown("close it", ctx -> {
            CIRCLE.forEach(path -> library().removeResource(path));
            IResourcePath saved = ctx.get("saved");
            if (saved != null) library().removeResource(saved);
            KilaUiTestKit.editor(ctx).closeCurrentProject(false, null);
            IResourcePath graph = ctx.get("graph");
            if (graph != null) VFXGraphResource.INSTANCE.getResourceInstance().listWritableProviders().getFirst().removeResource(graph);
            ctx.mc().setScreen(null);
        });
    }

    private static VFXGraph onMesh() {
        var graph = new VFXGraph(false);
        var system = new VfxGraphs(graph).rate(200).start(SetAttributeBlock.Lifetime.class, 1f).start(SetAttributeBlock.Size.class, 0.05f);
        var point = graph.addNode(MeshPointNode.class, -300, 0);
        graph.connect(point, "position", graph.addBlock(system.initialize, SetAttributeBlock.Position.class), "value");
        graph.expose("shape", VFXTypes.MESH, SPHERE, point, "mesh");
        graph.arrange();
        return graph;
    }

    private static void made(ScenarioBuilder s) {
        s.step("open the position", ctx -> view(ctx).open(position(ctx)))
                .ticks(8)
                .step("choose the node", ctx -> select(ctx, List.of(feeding(ctx))))
                .click("right-click it", ctx -> view(ctx).getModelElement(feeding(ctx)), 1)
                .frames(5);
        menu(s, text("photon.vfx.editor.function.make"));
        s.ticks(10)
                .screenshot("a function of its own")
                .step("it is a function now", ctx -> {
                    ctx.require("a call", feeding(ctx) instanceof SubgraphNodeModel);
                    ctx.check("of a VFX function", call(ctx).getSubgraph() instanceof VFXFunctionGraph, "one", call(ctx).getSubgraph());
                    equal(ctx, "with the names of what it is for", List.of("Mesh", "Position"), call(ctx).getPorts().stream().map(port -> port.getTitle().getString()).toList());
                    ctx.check("called one", !VfxEditing.texts(view(ctx).getModelElement(call(ctx)), text("photon.vfx.editor.function")).isEmpty());
                    ctx.check("given the mesh", call(ctx).getInputsById().values().stream().anyMatch(port -> port.isConnected() && port.getDataTypeHandle().equals(VFXTypes.MESH)));
                    plays(ctx);
                });
    }

    private static void published(ScenarioBuilder s) {
        s.step("choose the call", ctx -> {
                    ctx.put("local", call(ctx).getSubgraphModel().getUid());
                    select(ctx, List.of(call(ctx)));
                })
                .click("right-click the call", ctx -> view(ctx).getModelElement(call(ctx)), 1)
                .frames(5)
                .hover("save it", ctx -> entry(ctx, text("photon.vfx.editor.publish")))
                .frames(5)
                .click("to the first", ctx -> entry(ctx, library().getDisplayName().getString()), 0)
                .ticks(10)
                .step("it is used from there", ctx -> {
                    ctx.require("from the library", !call(ctx).isReferencingLocalSubgraph());
                    ctx.put("saved", VFXFunctionGraphResource.all().keySet().stream().filter(path -> library().hasResource(path)).toList().getLast());
                    ctx.check("with its mesh", call(ctx).getInputsById().values().stream().anyMatch(port -> port.isConnected() && port.getDataTypeHandle().equals(VFXTypes.MESH)));
                    ctx.check("nothing left here", graph(ctx).graphModel.findLocalSubgraphByUid(ctx.get("local")) == null);
                    plays(ctx);
                });
        click(s, UNDO);
        s.ticks(5).step("or not", ctx -> {
            ctx.check("its own again", call(ctx).isReferencingLocalSubgraph() && call(ctx).getSubgraph() != null);
            plays(ctx);
        });
        click(s, VfxEditing.REDO);
        s.ticks(5).step("and yes", ctx -> ctx.check("from the library", !call(ctx).isReferencingLocalSubgraph()));
    }

    private static void changed(ScenarioBuilder s) {
        twice(s, "go there", ctx -> view(ctx).getModelElement(call(ctx)));
        s.ticks(10)
                .screenshot("the function")
                .step("change it", ctx -> {
                    ctx.require("the function is open", view(ctx).getGraph() instanceof VFXFunctionGraph);
                    ctx.check("with its nodes", view(ctx).getGraph().graphModel.getNodeModels().stream().allMatch(node -> view(ctx).getModelElement(node) != null));
                    VfxEditing.translated(ctx);
                    var point = view(ctx).getGraph().graphModel.getNodeModels().stream().filter(node -> VFXGraph.nodeOf(node) instanceof MeshPointNode).map(NodeModel.class::cast).findFirst().orElseThrow();
                    view(ctx).edit(() -> VFXGraph.setInput(point, "center", new Vector3f(0, 10, 0)));
                    ctx.<GraphEditorView>get("view").notifySaved();
                    ctx.<GraphEditorView>get("view").popToLevel(0);
                })
                .ticks(10)
                .step("the graph has the new one", ctx -> {
                    var point = call(ctx).getSubgraph().graphModel.getNodeModels().stream().filter(node -> VFXGraph.nodeOf(node) instanceof MeshPointNode).map(NodeModel.class::cast).findFirst().orElseThrow();
                    equal(ctx, "ten up", new Vector3f(0, 10, 0), VfxEditing.value(point, "center"));
                    ctx.check("with its mesh", call(ctx).getInputsById().values().stream().anyMatch(port -> port.isConnected() && port.getDataTypeHandle().equals(VFXTypes.MESH)));
                    plays(ctx);
                });
    }

    private static void brought(ScenarioBuilder s) {
        s.step("choose it once more", ctx -> select(ctx, List.of(call(ctx))))
                .click("right-click it there", ctx -> view(ctx).getModelElement(call(ctx)), 1)
                .frames(5);
        menu(s, text("photon.vfx.editor.bring"));
        s.ticks(10).step("it is of this graph again", ctx -> {
            ctx.check("its own", call(ctx).isReferencingLocalSubgraph() && call(ctx).getSubgraph() instanceof VFXFunctionGraph);
            ctx.check("with its mesh", call(ctx).getInputsById().values().stream().anyMatch(port -> port.isConnected() && port.getDataTypeHandle().equals(VFXTypes.MESH)));
            plays(ctx);
        });
    }

    /** A shader function that a VFX graph uses has the same canvas, but can only call its like. */
    private static void shader(ScenarioBuilder s) {
        s.step("open a shader function", ctx -> {
                    var model = graph(ctx).graphModel;
                    var function = model.createLocalSubgraphInstance(PhotonShaderFunctionGraph.class);
                    model.addLocalSubgraph(function);
                    var call = model.createNodeWithType(SubgraphNodeModel.class, "shader", new Vector2f(-900, 400), null, made -> made.setLocalSubgraph(function), SpawnFlags.DEFAULT);
                    call.defineNode();
                    ctx.put("shader", call);
                    ctx.<GraphEditorView>get("view").enterSubgraph(call);
                })
                .ticks(10)
                .click("right-click the canvas", ctx -> view(ctx), 1)
                .frames(5)
                .screenshot("a shader function")
                .step("no use for those of VFX graphs", ctx -> ctx.check("not offered", ctx.query().withText(text("photon.vfx.editor.function.use")).visible().list().isEmpty()));
        menu(s, text("photon.vfx.editor.function.new"));
        s.ticks(5)
                .step("one of its kind", ctx -> {
                    var made = view(ctx).getGraph().graphModel.getNodeModels().stream().filter(SubgraphNodeModel.class::isInstance).map(node -> ((SubgraphNodeModel) node).getSubgraph()).toList();
                    ctx.check("a shader function", made.size() == 1 && made.getFirst() instanceof PhotonShaderFunctionGraph, "one", made);
                    ctx.<GraphEditorView>get("view").popToLevel(0);
                    graph(ctx).graphModel.deleteNode(ctx.get("shader"), true, true);
                })
                .ticks(10);
    }

    /** Where a value comes from can be a function. */
    private static void chosen(ScenarioBuilder s) {
        s.step("back to the emitters", ctx -> {
                    view(ctx).close();
                    view(ctx).edit(() -> graph(ctx).graphModel.deleteWires(List.copyOf(position(ctx).getInputsById().get("value").getConnectedWires())));
                    VFXGraph.setInput(position(ctx), "value", new Vector3f(1, 2, 3));
                    view(ctx).reveal(position(ctx));
                })
                .ticks(10)
                .click("the source", ctx -> inside(configurator(ctx, "vfx.attribute.position"), SOURCE), 0)
                .frames(5);
        s.hover("a function", ctx -> entry(ctx, text("photon.vfx.editor.source.function"))).frames(5)
                .screenshot("the functions there are");
        menu(s, text("photon.vfx.function.wobble"));
        s.ticks(10)
                .screenshot("wobbling")
                .step("it wobbles", ctx -> {
                    var output = VFXOutline.sourceOf(position(ctx).getInputsById().get("value"));
                    ctx.require("fed by a function", output != null && output.getNodeModel() instanceof SubgraphNodeModel);
                    var call = (SubgraphNodeModel) output.getNodeModel();
                    equal(ctx, "around where it was", new Vector3f(1, 2, 3), call.getInputsById().values().iterator().next().getEmbeddedValue().getValue());
                    equal(ctx, "a little", 0.2f, call.getInputsById().values().stream().skip(1).findFirst().orElseThrow().getEmbeddedValue().getValue());
                    VfxEditing.translated(ctx);
                    plays(ctx);
                });
    }

    /** Two that use each other: either opens, and a graph finds both. */
    private static void circle(ScenarioBuilder s) {
        s.step("two that use each other", ctx -> {
                    for (var path : CIRCLE) library().addResource(path, VFXFunctionGraphResource.INSTANCE.serializeGraphResource(calling(null)));
                    for (int i = 0; i < 2; i++) library().addResource(CIRCLE.get(i), VFXFunctionGraphResource.INSTANCE.serializeGraphResource(calling(CIRCLE.get(1 - i))));
                    var call = calls(graph(ctx), CIRCLE.getFirst());
                    ctx.require("the graph finds the first", call.getSubgraph() instanceof VFXFunctionGraph);
                    var within = call.getSubgraph().graphModel.getNodeModels().stream().filter(SubgraphNodeModel.class::isInstance).map(SubgraphNodeModel.class::cast).findFirst().orElseThrow();
                    ctx.check("and that the second", within.getSubgraph() instanceof VFXFunctionGraph, "a function", within.getSubgraph());
                    graph(ctx).graphModel.deleteNode(call, true, true);
                    GraphLibrary.open(VFXFunctionGraphResource.INSTANCE, CIRCLE.getFirst(), KilaUiTestKit.editor(ctx));
                })
                .ticks(10)
                .screenshot("one of two that use each other")
                .step("it is open", ctx -> {
                    var view = (GraphEditorView) ctx.query().type(GraphEditorView.class).visible().list().getLast().element();
                    ctx.check("with its call", view.getCurrentView().getGraph() instanceof VFXFunctionGraph function && function.graphModel.getNodeModels().stream()
                            .anyMatch(node -> node instanceof SubgraphNodeModel call && CIRCLE.getLast().equals(call.getExternalPath()) && !call.getOutputsById().isEmpty()));
                });
    }

    private static VFXFunctionGraph calling(@Nullable IResourcePath other) {
        var function = new VFXFunctionBuilder();
        function.output("place", RenderTypeGraphTypes.VEC3, function.node(MeshPointNode.class, 0, 0), "position");
        function.graph().graphModel.setReferenceResolver(path -> VFXFunctionGraphResource.INSTANCE.deserializeGraphResource(library().getResource(path), null));
        if (other != null) calls(function.graph(), other);
        return function.graph();
    }

    private static SubgraphNodeModel calls(Graph graph, IResourcePath function) {
        var call = graph.graphModel.createNodeWithType(SubgraphNodeModel.class, "call", new Vector2f(-900, 0), null, made -> made.setExternalSubgraph(function), SpawnFlags.DEFAULT);
        call.defineNode();
        return call;
    }

    private static IResourceProvider<CompoundTag> library() {
        return VFXFunctionGraphResource.INSTANCE.getResourceInstance().listWritableProviders().getFirst();
    }

    private static NodeModel position(TestContext ctx) {
        return VFXOutline.of(graph(ctx)).emitters().getFirst().initialize().getBlocks().stream().filter(block -> VFXGraph.nodeOf(block) instanceof SetAttributeBlock.Position).findFirst().orElseThrow();
    }

    private static AbstractNodeModel feeding(TestContext ctx) {
        return (AbstractNodeModel) VFXOutline.sourceOf(position(ctx).getInputsById().get("value")).getNodeModel();
    }

    private static SubgraphNodeModel call(TestContext ctx) {
        return (SubgraphNodeModel) feeding(ctx);
    }

    private static void plays(TestContext ctx) {
        var errors = VFXCompiler.compile(graph(ctx)).errors();
        ctx.check("without errors", errors.isEmpty(), List.of(), errors);
    }
}
