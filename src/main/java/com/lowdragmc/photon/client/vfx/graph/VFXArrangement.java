package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.nodes.logic.ExpressionNode;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.port.PortOrientation;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandle;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.BlockNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ICustomNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.photon.client.vfx.graph.block.CustomBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VFXBlock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.joml.Vector2f;

/**
 * Places the nodes of a graph that was built in code: a column per particle system, from top to bottom, and what feeds
 * its blocks on the left of it. Nothing is drawn yet, so how big a node will be is worked out from what it has; the
 * {@code vfx_arrangement} scenario holds that against the real ones.
 */
final class VFXArrangement {
    private static final float ROW = 16;
    private static final float CONTEXT_WIDTH = 210;
    private static final float NODE_WIDTH = 210;
    private static final float GAP = 40;
    /** What the editors of these take beyond a row, while nothing is connected. */
    private static final Map<TypeHandle, Float> TALL = Map.of(VFXTypes.MESH, 80f, VFXTypes.VOLUME, 120f);

    private final VFXGraph graph;
    private final Map<ContextNodeModel, Integer> columns = new LinkedHashMap<>();
    private final Map<AbstractNodeModel, Set<AbstractNodeModel>> feeds = new HashMap<>();

    private VFXArrangement(VFXGraph graph) {
        this.graph = graph;
    }

    static void apply(VFXGraph graph) {
        new VFXArrangement(graph).apply();
    }

    private void apply() {
        var above = new HashMap<ContextNodeModel, Set<ContextNodeModel>>();
        for (var wire : graph.graphModel.getWireModels()) {
            if (!(wire.getFromPort() instanceof PortModel from) || !(wire.getToPort() instanceof PortModel to)) continue;
            var source = ownerOf(from);
            var target = ownerOf(to);
            if (to.getOrientation() == PortOrientation.Vertical) {
                if (source instanceof ContextNodeModel a && target instanceof ContextNodeModel b && from.getNodeModel() == a) {
                    above.computeIfAbsent(b, key -> new HashSet<>()).add(a);
                }
            } else {
                feeds.computeIfAbsent(target, key -> new LinkedHashSet<>()).add(source);
            }
        }
        var contexts = new ArrayList<ContextNodeModel>();
        for (var node : graph.graphModel.getNodeModels()) {
            if (node instanceof ContextNodeModel context) contexts.add(context);
        }
        for (var context : contexts) {
            if (!columns.containsKey(context)) mark(context, above, contexts, (int) columns.values().stream().distinct().count());
        }

        float left = 0;
        var placed = new HashSet<AbstractNodeModel>();
        for (int column = 0; columns.containsValue(column); column++) {
            int at = column;
            var own = contexts.stream().filter(context -> columns.get(context) == at).toList();
            int depth = own.stream().mapToInt(context -> depth(context, new HashSet<>())).max().orElse(0);
            left += depth * (NODE_WIDTH + GAP);
            float top = 0;
            int across = 1;
            var waiting = new ArrayList<>(own);
            while (!waiting.isEmpty()) {
                // whatever has nothing above it left to place; a loop is cut where it is first met
                var next = waiting.stream().filter(context -> above.getOrDefault(context, Set.of()).stream().noneMatch(waiting::contains))
                        .toList();
                if (next.isEmpty()) next = List.of(waiting.getFirst());
                waiting.removeAll(next);
                across = Math.max(across, next.size());
                float height = 0, fed = 0;
                for (int i = 0; i < next.size(); i++) {
                    next.get(i).setPosition(new Vector2f(left + i * (CONTEXT_WIDTH + GAP), top));
                    height = Math.max(height, height(next.get(i)));
                    fed += placeFeeds(next.get(i), left, top + fed, placed);
                }
                top += Math.max(height, fed) + GAP;
            }
            left += across * (CONTEXT_WIDTH + GAP) + GAP;
        }
    }

    private void mark(ContextNodeModel from, Map<ContextNodeModel, Set<ContextNodeModel>> above, List<ContextNodeModel> all, int column) {
        if (columns.putIfAbsent(from, column) != null) return;
        above.getOrDefault(from, Set.of()).forEach(context -> mark(context, above, all, column));
        for (var context : all) {
            if (above.getOrDefault(context, Set.of()).contains(from)) mark(context, above, all, column);
        }
    }

    private int depth(AbstractNodeModel node, Set<AbstractNodeModel> path) {
        if (!path.add(node)) return 0;
        int depth = feeds.getOrDefault(node, Set.of()).stream().mapToInt(source -> 1 + depth(source, path)).max().orElse(0);
        path.remove(node);
        return depth;
    }

    /** Puts what feeds {@code target} on its left, one below the other. How far down that goes. */
    private float placeFeeds(AbstractNodeModel target, float left, float top, Set<AbstractNodeModel> placed) {
        float height = 0;
        for (var source : feeds.getOrDefault(target, Set.of())) {
            if (!placed.add(source)) continue;
            float x = left - NODE_WIDTH - GAP;
            source.setPosition(new Vector2f(x, top + height));
            height += Math.max(height(source), placeFeeds(source, x, top + height, placed)) + 2 * ROW;
        }
        return height;
    }

    private static AbstractNodeModel ownerOf(PortModel port) {
        var node = (AbstractNodeModel) port.getNodeModel();
        return node instanceof BlockNodeModel block && block.getContextNodeModel() != null ? block.getContextNodeModel() : node;
    }

    private static float height(AbstractNodeModel node) {
        if (!(node instanceof NodeModel model)) return 2 * ROW;
        long inputs = model.getInputsById().values().stream().filter(port -> port.getOrientation() == PortOrientation.Horizontal).count();
        long outputs = model.getOutputsById().values().stream().filter(port -> port.getOrientation() == PortOrientation.Horizontal).count();
        float height = 30 + ROW * (model.getNodeOptions().size() + Math.max(inputs, outputs));
        for (var port : model.getInputsById().values()) {
            if (!port.isConnected()) height += TALL.getOrDefault(port.getDataTypeHandle(), 0f);
        }
        if (node instanceof ICustomNodeModel custom && custom.getNode() instanceof VFXBlock block) height += block.extraHeight();
        if (node instanceof ICustomNodeModel custom && custom.getNode() instanceof ExpressionNode) height += CustomBlock.listHeight((int) Math.max(inputs, outputs));
        if (node instanceof ContextNodeModel context) {
            height += 84;
            for (var block : context.getBlocks()) height += height(block);
        }
        return height;
    }
}
