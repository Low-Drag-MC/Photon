package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.editor.resource.IResourceProvider;
import com.lowdragmc.lowdraglib2.gui.util.TreeBuilder;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.graph.Graph;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.GraphResource;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.SpawnFlags;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.graph.GraphModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.GraphElementModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.BlockNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.SubgraphNodeModel;
import com.lowdragmc.photon.client.vfx.graph.VFXFunctionGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.group.GroupInputNode;
import com.lowdragmc.photon.gui.editor.resource.GraphLibrary;
import com.lowdragmc.photon.gui.editor.resource.VFXFunctionGraphResource;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import org.joml.Vector2f;

/** What a canvas with nodes offers to do with functions of the library. */
final class FunctionMenu {
    private static final String UNNAMED = "photon.vfx.editor.function";

    private FunctionMenu() {
    }

    /** @param chosen what is selected */
    static void addTo(TreeBuilder.Menu menu, VFXGraphView view, List<GraphElementModel> chosen, Vector2f at) {
        menu.remove("graph.create_subgraph_from_selection").remove("graph.commands.create_local_subgraph").remove("graph.commands.create_foreign_local_subgraph");
        var nodes = chosen.stream().filter(AbstractNodeModel.class::isInstance).toList();
        if (!nodes.isEmpty() && nodes.stream().allMatch(FunctionMenu::canMove)) menu.leaf("photon.vfx.editor.function.make", () -> view.edit("photon.vfx.editor.function.make", () -> {
            var made = model(view).extractSelectionToLocalSubgraph(chosen, Platform.getFrozenRegistry());
            if (made != null) made.setName(UNNAMED);
        }));
        else if (chosen.isEmpty()) menu.leaf("photon.vfx.editor.function.new", () -> view.edit("photon.vfx.editor.function.new", () -> {
            var graph = Objects.requireNonNull(view.getGraph());
            var function = model(view).createLocalSubgraphInstance(accepts(graph, VFXFunctionGraphResource.INSTANCE) ? VFXFunctionGraph.class : graph.getClass());
            model(view).addLocalSubgraph(function);
            model(view).createNodeWithType(SubgraphNodeModel.class, UNNAMED, at, null, made -> made.setLocalSubgraph(function), SpawnFlags.DEFAULT).defineNode();
        }));
        var accepted = VFXFunctionGraphResource.kinds().stream().filter(kind -> accepts(Objects.requireNonNull(view.getGraph()), kind)).toList();
        var known = VFXFunctionGraphResource.all().entrySet().stream().filter(function -> accepted.contains(function.getValue()) && !function.getKey().equals(view.savedAt())).toList();
        if (!known.isEmpty()) {
            menu.branch("photon.vfx.editor.function.use", branch -> known.forEach(function -> branch.leaf(function.getValue().getIcon(),
                    VFXFunctionGraphResource.nameOf(function.getKey(), function.getValue()), () -> use(view, function.getKey(), function.getValue(), at))));
        }
        if (chosen.size() != 1 || !(chosen.getFirst() instanceof SubgraphNodeModel call) || call.getSubgraph() == null) return;
        if (!call.isReferencingLocalSubgraph()) {
            menu.leaf("photon.vfx.editor.bring", () -> bring(view, call));
            return;
        }
        var kind = VFXFunctionGraphResource.kindOf(call.getSubgraph());
        var places = kind == null ? List.<IResourceProvider<CompoundTag>>of() : kind.getResourceInstance().listWritableProviders();
        if (!places.isEmpty()) menu.branch("photon.vfx.editor.publish", branch -> {
            for (var place : places) branch.leaf(place.getType().getIcon(), place.getDisplayName(), () -> publish(view, call, kind, place));
        });
    }

    /** Whether {@code graph} can call functions of that kind: a shader has no use for those of VFX graphs. */
    private static boolean accepts(Graph graph, GraphResource<? extends Graph> kind) {
        var sample = kind.createGraph();
        return sample.getClass() == graph.getClass() || graph.acceptsSubgraphGraph(sample);
    }

    /** A module and what a module group is given stay where they are. */
    private static boolean canMove(Object node) {
        return node instanceof NodeModel && !(node instanceof BlockNodeModel) && !(node instanceof ContextNodeModel) && !(VFXGraph.nodeOf((NodeModel) node) instanceof GroupInputNode);
    }

    private static GraphModel model(VFXGraphView view) {
        return Objects.requireNonNull(view.getGraph()).graphModel;
    }

    private static void use(VFXGraphView view, IResourcePath path, GraphResource<?> kind, Vector2f at) {
        view.edit("photon.vfx.editor.function.use", () -> call(model(view), path, kind, at));
    }

    static SubgraphNodeModel call(GraphModel graph, IResourcePath path, GraphResource<?> kind, Vector2f at) {
        var call = graph.createNodeWithType(SubgraphNodeModel.class, VFXFunctionGraphResource.nameOf(path, kind), at, null, made -> made.setExternalSubgraph(path), SpawnFlags.DEFAULT);
        call.defineNode();
        return call;
    }

    /** Moves a function of this graph into the library, for all graphs to use. */
    static <G extends Graph> void publish(VFXGraphView view, SubgraphNodeModel call, GraphResource<G> kind, IResourceProvider<CompoundTag> place) {
        var local = call.getSubgraphModel();
        @SuppressWarnings("unchecked")
        var path = GraphLibrary.add(place, call.getTitle().getString(), kind.serializeGraphResource((G) call.getSubgraph()));
        if (path == null) return;
        view.edit("photon.vfx.editor.publish", () -> {
            call.setExternalSubgraph(path);
            call.defineNode();
            call.getGraphModel().removeLocalSubgraph(local);
        });
        view.rebuildGraphUI();
    }

    /** Makes a function of the library one of this graph alone. */
    static void bring(VFXGraphView view, SubgraphNodeModel call) {
        var function = call.getSubgraph();
        var kind = function == null ? null : VFXFunctionGraphResource.kindOf(function);
        if (kind == null) return;
        view.edit("photon.vfx.editor.bring", () -> {
            var own = call.getGraphModel().createLocalSubgraphInstance(function.getClass());
            own.deserializeNBT(Platform.getFrozenRegistry(), function.graphModel.serializeNBT(Platform.getFrozenRegistry()));
            own.setUid(UUID.randomUUID());
            call.getGraphModel().addLocalSubgraph(own);
            call.setLocalSubgraph(own);
            call.defineNode();
        });
        view.rebuildGraphUI();
    }
}
