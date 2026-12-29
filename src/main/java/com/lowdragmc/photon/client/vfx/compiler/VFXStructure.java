package com.lowdragmc.photon.client.vfx.compiler;

import com.lowdragmc.kilagraph.rendertype.nodes.logic.ExpressionNode;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.port.IPort;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.ModelState;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.BlockNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ConstantNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.VariableNodeModel;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.context.EventContext;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputEventContext;
import com.lowdragmc.photon.client.vfx.graph.context.SimulationStageContext;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** A disabled context counts as not there. */
record VFXStructure(List<Chain> chains, List<Step<OutputEventContext>> outputEvents) {
    private static final String MATHS = "com.lowdragmc.kilagraph.rendertype.nodes.";

    /** @param triggered whether particles of some system ask for births here */
    record Chain(Step<InitializeContext> initialize, List<Step<SpawnContext>> spawners, List<Step<EventContext>> events,
                 boolean triggered, List<Step<UpdateContext>> updates, List<Step<OutputContext>> outputs) {
    }

    /** @param model null for one nobody put there */
    record Step<T extends VFXContext>(@Nullable ContextNodeModel model, T context) {
        List<NodeModel> blocks() {
            return model == null ? List.of() : VFXStructure.blocks(model);
        }
    }

    static List<NodeModel> blocks(ContextNodeModel section) {
        var blocks = new ArrayList<NodeModel>();
        for (var block : section.getBlocks()) {
            if (block.getState() != ModelState.DISABLED) blocks.add(block);
        }
        return blocks;
    }

    static VFXStructure of(VFXGraph graph, BiConsumer<NodeModel, Component> errors) {
        var chains = new ArrayList<Chain>();
        var events = new ArrayList<Step<OutputEventContext>>();
        for (var node : graph.graphModel.getNodeModels()) {
            var event = step(node, OutputEventContext.class);
            if (event != null) events.add(event);
            var initialize = step(node, InitializeContext.class);
            if (initialize == null) continue;
            var line = line(initialize.model, errors);
            var updates = new ArrayList<Step<UpdateContext>>();
            var outputs = new ArrayList<Step<OutputContext>>();
            for (var at : line) {
                var update = step(at, UpdateContext.class);
                if (update != null) updates.add(update);
                for (var output : across(at.getOutputsById().get(VFXContext.FLOW_OUT), OutputContext.class)) {
                    if (outputs.stream().noneMatch(known -> known.model == output.model)) outputs.add(output);
                }
            }
            // particles fly, age and die even where nothing else happens to them
            if (updates.stream().allMatch(update -> update.context instanceof SimulationStageContext) && (updates.isEmpty() || initialize.context.grid() == null)) {
                updates.addFirst(new Step<>(null, new UpdateContext()));
            }
            chains.add(new Chain(initialize, previous(initialize, SpawnContext.class), previous(initialize, EventContext.class),
                    isTriggered(initialize), List.copyOf(updates), List.copyOf(outputs)));
        }
        return new VFXStructure(List.copyOf(chains), List.copyOf(events));
    }

    /**
     * The Initialize, then the Update and the stages below it, or stages alone. One that is switched off is passed
     * through: what comes after it still belongs to the system.
     */
    private static List<ContextNodeModel> line(ContextNodeModel initialize, BiConsumer<NodeModel, Component> errors) {
        var line = new ArrayList<>(List.of(initialize));
        while (true) {
            var on = new ArrayList<ContextNodeModel>();
            var off = new ArrayList<ContextNodeModel>();
            for (var port : connected(line.getLast().getOutputsById().get(VFXContext.FLOW_OUT))) {
                if (port.getNodeModel() instanceof ContextNodeModel next && VFXContext.of(next) instanceof UpdateContext) {
                    (next.getState() == ModelState.DISABLED ? off : on).add(next);
                }
            }
            for (int i = 1; i < on.size(); i++) errors.accept(on.get(i), Component.translatable("vfx.error.second_update"));
            on.addAll(off);
            if (on.isEmpty() || line.contains(on.getFirst())) return line;
            line.add(on.getFirst());
        }
    }

    static List<Step<VFXContext>> targets(NodeModel trigger) {
        return across(trigger.getOutputsById().get(TriggerBlock.EVENT), VFXContext.class);
    }

    private static boolean isTriggered(Step<InitializeContext> initialize) {
        return !triggers(initialize.model).isEmpty();
    }

    /** The sections with a trigger that sets off {@code initialize}. */
    static Set<ContextNodeModel> triggers(NodeModel initialize) {
        var sections = new LinkedHashSet<ContextNodeModel>();
        for (var port : connected(initialize.getInputsById().get(VFXContext.FLOW_IN))) {
            if (TriggerBlock.isActive(port.getNodeModel()) && port.getNodeModel() instanceof BlockNodeModel trigger) sections.add(trigger.getContextNodeModel());
        }
        return sections;
    }

    private static <T extends VFXContext> List<Step<T>> previous(Step<?> to, Class<T> type) {
        return across(to.model.getInputsById().get(VFXContext.FLOW_IN), type);
    }

    private static <T extends VFXContext> List<Step<T>> across(@Nullable PortModel port, Class<T> type) {
        var found = new ArrayList<Step<T>>();
        for (var other : connected(port)) {
            var step = step(other.getNodeModel(), type);
            if (step != null) found.add(step);
        }
        return found;
    }

    /** Whether nothing that {@code input} is computed from changes on its own: only constants, variables and plain maths. */
    static boolean isSteady(@Nullable PortModel input) {
        for (var source : connected(input)) {
            var node = source.getNodeModel();
            if (node instanceof ConstantNodeModel || node instanceof VariableNodeModel) continue;
            if (!(node instanceof NodeModel maths) || !isMaths(VFXGraph.nodeOf(maths)) || !maths.getInputsById().values().stream().allMatch(VFXStructure::isSteady)) return false;
        }
        return true;
    }

    private static boolean isMaths(@Nullable Object node) {
        if (node == null || node instanceof ExpressionNode) return false;
        var where = node.getClass().getPackageName() + ".";
        return where.startsWith(MATHS + "math.") || where.startsWith(MATHS + "logic.") || where.startsWith(MATHS + "channel.");
    }

    private static List<PortModel> connected(@Nullable PortModel port) {
        var found = new ArrayList<PortModel>();
        if (port == null) return found;
        var ports = new ArrayList<IPort>();
        port.getConnectedPorts(ports);
        for (var other : ports) {
            if (other instanceof PortModel model) found.add(model);
        }
        return found;
    }

    @Nullable
    private static <T extends VFXContext> Step<T> step(@Nullable Object node, Class<T> type) {
        if (!(node instanceof ContextNodeModel model) || model.getState() == ModelState.DISABLED) return null;
        var context = VFXContext.of(model);
        return type.isInstance(context) ? new Step<>(model, type.cast(context)) : null;
    }
}
