package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.nodes.logic.ExpressionNode;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.port.PortOrientation;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandle;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ICustomNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline.Emitter;
import com.lowdragmc.photon.client.vfx.graph.block.CustomBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VFXBlock;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.group.GroupContext;
import com.lowdragmc.photon.client.vfx.graph.inherit.Inheritance;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToDoubleFunction;
import org.joml.Vector2f;

/**
 * Emitters go in columns, what is computed for a module on the left of the origin. Sizes are worked out rather than
 * measured; the {@code vfx_arrangement} scenario holds them against the real thing.
 */
public final class VFXArrangement {
    public static final float CARD_WIDTH = 196;
    public static final float CARD_GAP = 30;
    public static final float CARD_TITLE = 19;
    public static final float CARD_SECTION = 14;
    public static final float CARD_ROW = 12;
    public static final float NODE_WIDTH = 210;
    public static final float NODE_GAP = 40;
    private static final float ROW = 16;
    /** How much wider than high the emitters are laid out. */
    private static final double SHAPE = 1.5;
    /** What the editors of these take beyond a row, while nothing is connected. */
    private static final Map<TypeHandle, Float> TALL = Map.of(VFXTypes.MESH, 80f, VFXTypes.VOLUME, 120f, VFXTypes.POINTS, 110f, VFXTypes.LIST, 24f);
    private static final Map<TypeHandle, Float> WIDE = Map.of(RenderTypeGraphTypes.VEC3, 45f, RenderTypeGraphTypes.VEC4, 60f, VFXTypes.LIST, 100f);

    private VFXArrangement() {
    }

    /** The cards and the canvas of everything on them. */
    public static void apply(VFXGraph graph) {
        var outline = VFXOutline.of(graph);
        applyToCards(outline, card -> 0);
        ((VFXGraphModel) graph.graphModel).getCanvases().clear();
        var placed = new HashSet<AbstractNodeModel>();
        for (var node : graph.graphModel.getNodeModels()) {
            if (node == null) continue;
            var place = outline.placeOf(node);
            if (place == node && !(node instanceof ContextNodeModel)) node.setPosition(new Vector2f());
            if (placed.add(place)) placeFeeds(outline, place, place, 0, 0, placed);
        }
    }

    public static void apply(VFXGraph graph, AbstractNodeModel place) {
        ((VFXGraphModel) graph.graphModel).getCanvases().remove(place.getUid());
        var outline = VFXOutline.of(graph);
        placeFeeds(outline, place, place, 0, 0, new HashSet<>());
    }

    /** @param more what a card takes beyond its lines */
    public static void applyToCards(VFXOutline outline, ToDoubleFunction<ContextNodeModel> more) {
        var heights = new LinkedHashMap<ContextNodeModel, Float>();
        var shared = outline.shared();
        for (var emitter : outline.emitters()) heights.put(emitter.initialize(), height(emitter) + list(shared.of(emitter.initialize()).size()));
        for (var context : outline.loose()) {
            var computed = new HashSet<>(shared.of(context));
            var inputs = VFXContext.of(context) instanceof GroupContext group ? group.inputs(outline) : List.<NodeModel>of();
            inputs.forEach(computed::remove);
            heights.put(context, CARD_TITLE + 3 + CARD_SECTION + CARD_ROW * context.getBlockCount() + list(computed.size()) + list(inputs.size()));
        }
        if (heights.isEmpty()) return;
        heights.replaceAll((card, height) -> height + (float) more.applyAsDouble(card));
        var causes = causes(outline);
        double total = heights.values().stream().mapToDouble(height -> height + CARD_GAP).sum();
        int count = (int) Math.clamp(Math.round(Math.sqrt(SHAPE * total / (CARD_WIDTH + CARD_GAP))), 1, heights.size());
        var ends = new float[count];
        var columns = new HashMap<ContextNodeModel, Integer>();
        var waiting = new LinkedHashSet<>(heights.keySet());
        while (!waiting.isEmpty()) {
            // whatever has nothing left that sets it off; a loop is cut where it is first met
            var next = waiting.stream().filter(card -> causes.getOrDefault(card, Set.of()).stream().noneMatch(waiting::contains))
                    .findFirst().orElse(waiting.getFirst());
            waiting.remove(next);
            int behind = causes.getOrDefault(next, Set.of()).stream().mapToInt(cause -> columns.getOrDefault(cause, -1) + 1).max().orElse(0);
            int column = behind < count ? behind : 0;
            for (int i = column + 1; i < count; i++) {
                if (ends[i] < ends[column]) column = i;
            }
            columns.put(next, column);
            next.setPosition(new Vector2f(column * (CARD_WIDTH + CARD_GAP), ends[column]));
            ends[column] += heights.get(next) + CARD_GAP;
        }
    }

    private static Map<ContextNodeModel, Set<ContextNodeModel>> causes(VFXOutline outline) {
        var causes = new HashMap<ContextNodeModel, Set<ContextNodeModel>>();
        var sections = new ArrayList<>(outline.loose());
        for (var emitter : outline.emitters()) sections.addAll(emitter.updates());
        for (var section : sections) {
            var card = outline.cardOf(section);
            for (var block : section.getBlocks()) {
                if (!TriggerBlock.is(block)) continue;
                for (var port : block.getOutputsById().get(TriggerBlock.EVENT).getConnectedPorts()) {
                    if (port.getNodeModel() instanceof ContextNodeModel set && set != card) causes.computeIfAbsent(set, key -> new LinkedHashSet<>()).add(card);
                }
            }
        }
        return causes;
    }

    /** Of rows under a heading, if there are any. */
    private static float list(int rows) {
        return rows == 0 ? 0 : CARD_SECTION + CARD_ROW * rows;
    }

    private static float height(Emitter emitter) {
        float height = CARD_TITLE + 3 + CARD_SECTION * emitter.borrowed().size();
        if (Inheritance.linkOf(emitter.initialize()).exists()) height += CARD_ROW;
        for (var section : emitter.sections()) height += CARD_SECTION + CARD_ROW * section.getBlockCount();
        return height;
    }

    /** @return how high what was placed is */
    private static float placeFeeds(VFXOutline outline, AbstractNodeModel place, AbstractNodeModel target, float left, float top,
                                    Set<AbstractNodeModel> placed) {
        float height = 0;
        for (var source : VFXOutline.sources(target)) {
            if (source == place || outline.placeOf(source) != place || !placed.add(source)) continue;
            float x = left - width(source) - NODE_GAP;
            source.setPosition(new Vector2f(x, top + height));
            height += Math.max(height(source), placeFeeds(outline, place, source, x, top + height, placed)) + 2 * ROW;
        }
        return height;
    }

    public static Vector2f room(VFXOutline outline, AbstractNodeModel place) {
        float left = -Float.MAX_VALUE, bottom = -Float.MAX_VALUE;
        for (var node : outline.nodesOf(place)) {
            left = Math.max(left, node.getPosition().x);
            bottom = Math.max(bottom, node.getPosition().y + height(node) + 2 * ROW);
        }
        return bottom == -Float.MAX_VALUE ? new Vector2f(-NODE_WIDTH - NODE_GAP, 0) : new Vector2f(left, bottom);
    }

    /** A long name makes a node wider. */
    public static float width(AbstractNodeModel node) {
        int letters = node.getTitle().getString().length() + (node instanceof NodeModel model ? model.getName().length() : 0);
        float width = NODE_WIDTH;
        if (node instanceof NodeModel model) {
            for (var port : model.getInputsById().values()) {
                if (!port.isConnected()) width = Math.max(width, NODE_WIDTH + WIDE.getOrDefault(port.getDataTypeHandle(), 0f));
            }
        }
        return Math.max(width, 60 + 7 * letters);
    }

    public static float height(AbstractNodeModel node) {
        if (!(node instanceof NodeModel model)) return 2 * ROW;
        long inputs = model.getInputsById().values().stream().filter(port -> port.getOrientation() == PortOrientation.Horizontal).count();
        long outputs = model.getOutputsById().values().stream().filter(port -> port.getOrientation() == PortOrientation.Horizontal).count();
        float height = 30 + ROW * (model.getNodeOptions().size() + Math.max(inputs, outputs));
        for (var port : model.getInputsById().values()) {
            if (!port.isConnected()) height += TALL.getOrDefault(port.getDataTypeHandle(), 0f);
        }
        if (node instanceof ICustomNodeModel custom && custom.getNode() instanceof VFXBlock block) height += block.extraHeight();
        if (node instanceof ICustomNodeModel custom && custom.getNode() instanceof ExpressionNode) height += CustomBlock.listHeight((int) Math.max(inputs, outputs));
        return height;
    }
}
