package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.ModelState;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.BlockNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.WirePortalEntryModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.WirePortalExitModel;
import com.lowdragmc.photon.client.vfx.graph.block.PositionPieceBlock;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.Nullable;

/**
 * A graph the way its editor shows it: emitters with their sections, and for every other node the one place it is worked
 * on. That is the module or section it feeds; what feeds several of them is a <em>shared</em> computation, a place of
 * its own. Unlike what the compiler makes of a graph, whatever is switched off is in here too.
 */
public final class VFXOutline {
    /** A context two emitters use is the first one's; the other one has it as {@code borrowed}. */
    public record Emitter(ContextNodeModel initialize, List<ContextNodeModel> sources, List<ContextNodeModel> updates,
                          List<ContextNodeModel> outputs, List<ContextNodeModel> borrowed) {
        public List<ContextNodeModel> sections() {
            var sections = new ArrayList<>(sources);
            sections.add(initialize);
            sections.addAll(updates);
            sections.addAll(outputs);
            return sections;
        }

        public String name() {
            return VFXContext.of(initialize) instanceof InitializeContext context ? context.name() : "";
        }

        /** Whether its particles are the cells of a grid, which nothing spawns. */
        public boolean isGrid() {
            return VFXContext.of(initialize) instanceof InitializeContext context && context.isGrid();
        }
    }

    private final List<Emitter> emitters = new ArrayList<>();
    private final List<ContextNodeModel> loose = new ArrayList<>();
    private final Map<AbstractNodeModel, AbstractNodeModel> places = new LinkedHashMap<>();
    /** The Initialize of the emitter a section is of. */
    private final Map<ContextNodeModel, ContextNodeModel> cards = new HashMap<>();

    private VFXOutline(VFXGraph graph) {
        var contexts = new ArrayList<ContextNodeModel>();
        var others = new ArrayList<AbstractNodeModel>();
        for (var node : graph.graphModel.getNodeModels()) {
            if (node instanceof ContextNodeModel context) contexts.add(context);
            else if (node != null) others.add(node);
        }
        var taken = new HashSet<ContextNodeModel>();
        for (var context : contexts) {
            if (VFXContext.of(context) instanceof InitializeContext) emitters.add(emitter(context, taken));
        }
        for (var context : contexts) {
            if (!taken.contains(context)) loose.add(context);
        }
        others.forEach(this::place);
        for (var emitter : emitters) emitter.sections().forEach(section -> cards.put(section, emitter.initialize()));
    }

    public static VFXOutline of(VFXGraph graph) {
        return new VFXOutline(graph);
    }

    /** The emitter of {@code initialize} as if there was no other: nothing of it is borrowed. */
    public static Emitter alone(ContextNodeModel initialize) {
        return emitter(initialize, new HashSet<>());
    }

    private static Emitter emitter(ContextNodeModel initialize, Set<ContextNodeModel> taken) {
        taken.add(initialize);
        var borrowed = new ArrayList<ContextNodeModel>();
        var sources = new ArrayList<ContextNodeModel>();
        for (var source : joined(initialize, VFXContext.FLOW_IN)) {
            (taken.add(source) ? sources : borrowed).add(source);
        }
        var updates = new ArrayList<ContextNodeModel>();
        var outputs = new ArrayList<ContextNodeModel>();
        var open = new ArrayList<>(List.of(initialize));
        for (int i = 0; i < open.size(); i++) {
            for (var next : joined(open.get(i), VFXContext.FLOW_OUT)) {
                if (!taken.add(next)) {
                    if (!updates.contains(next) && !outputs.contains(next)) borrowed.add(next);
                } else if (VFXContext.of(next) instanceof OutputContext) {
                    outputs.add(next);
                } else if (VFXContext.of(next) instanceof UpdateContext) {
                    updates.add(next);
                    open.add(next);
                } else {
                    taken.remove(next);
                }
            }
        }
        return new Emitter(initialize, List.copyOf(sources), List.copyOf(updates), List.copyOf(outputs), List.copyOf(borrowed));
    }

    /** What is joined to the end of {@code context}. */
    public static List<ContextNodeModel> next(ContextNodeModel context) {
        return joined(context, VFXContext.FLOW_OUT);
    }

    /** Whether the particles {@code output} shows are born as the pieces of a mesh. */
    public static boolean placesPieces(ContextNodeModel output) {
        return startsOf(output).stream().flatMap(start -> start.getBlocks().stream())
                .anyMatch(block -> block.getState() != ModelState.DISABLED && VFXGraph.nodeOf(block) instanceof PositionPieceBlock);
    }

    /** The Initialize of whatever {@code section} is about: those of all it is joined to, for a spawner. */
    public static List<ContextNodeModel> startsOf(ContextNodeModel section) {
        var starts = new ArrayList<ContextNodeModel>();
        var way = VFXContext.of(section) instanceof SpawnContext ? VFXContext.FLOW_OUT : VFXContext.FLOW_IN;
        var open = new ArrayList<>(List.of(section));
        var seen = new HashSet<>(open);
        for (int i = 0; i < open.size(); i++) {
            var context = open.get(i);
            if (VFXContext.of(context) instanceof InitializeContext) starts.add(context);
            else joined(context, way).stream().filter(seen::add).forEach(open::add);
        }
        return starts;
    }

    private static List<ContextNodeModel> joined(ContextNodeModel context, String flow) {
        var port = flow.equals(VFXContext.FLOW_IN) ? context.getInputsById().get(flow) : context.getOutputsById().get(flow);
        var found = new ArrayList<ContextNodeModel>();
        if (port == null) return found;
        for (var other : port.getConnectedPorts()) {
            if (other.getNodeModel() instanceof ContextNodeModel model && model != context) found.add(model);
        }
        return found;
    }

    private AbstractNodeModel place(AbstractNodeModel node) {
        if (node instanceof BlockNodeModel || node instanceof ContextNodeModel) return node;
        var known = places.get(node);
        if (known != null) return known;
        places.put(node, node);
        AbstractNodeModel place = null;
        for (var consumer : consumers(node)) {
            var at = place(consumer);
            if (place != null && place != at) {
                place = node;
                break;
            }
            place = at;
        }
        if (place == null) place = node;
        places.put(node, place);
        return place;
    }

    private static Collection<AbstractNodeModel> consumers(AbstractNodeModel node) {
        var consumers = new LinkedHashSet<AbstractNodeModel>();
        if (node instanceof WirePortalEntryModel entry) {
            for (var other : entry.getGraphModel().getNodeModels()) {
                if (other instanceof WirePortalExitModel exit && exit.getDeclarationModel() == entry.getDeclarationModel()) consumers.add(exit);
            }
        }
        for (var wire : node.getConnectedWires()) {
            if (wire.getFromPort() != null && wire.getFromPort().getNodeModel() == node && wire.getToPort() != null
                    && wire.getToPort().getNodeModel() instanceof AbstractNodeModel consumer) {
                consumers.add(consumer);
            }
        }
        return consumers;
    }

    public List<Emitter> emitters() {
        return emitters;
    }

    /** Events for code, and contexts that are not joined to anything. */
    public List<ContextNodeModel> loose() {
        return loose;
    }

    /** The module, section or shared computation that {@code node} is part of, or is. */
    public AbstractNodeModel placeOf(AbstractNodeModel node) {
        return places.getOrDefault(node, node);
    }

    /** Without {@code place} itself. */
    public List<AbstractNodeModel> nodesOf(AbstractNodeModel place) {
        var nodes = new ArrayList<AbstractNodeModel>();
        places.forEach((node, at) -> {
            if (at == place && node != place) nodes.add(node);
        });
        return nodes;
    }

    /** The shared computations {@code place} takes values from. */
    public Set<AbstractNodeModel> sharedBy(AbstractNodeModel place) {
        var shared = new LinkedHashSet<AbstractNodeModel>();
        var nodes = nodesOf(place);
        nodes.add(place);
        for (var node : nodes) {
            for (var source : sources(node)) {
                if (source != place && placeOf(source) == source) shared.add(source);
            }
        }
        return shared;
    }

    public static Set<AbstractNodeModel> sources(AbstractNodeModel node) {
        var sources = new LinkedHashSet<AbstractNodeModel>();
        if (node instanceof WirePortalExitModel exit) {
            for (var other : exit.getGraphModel().getNodeModels()) {
                if (other instanceof WirePortalEntryModel entry && entry.getDeclarationModel() == exit.getDeclarationModel()) sources.add(entry);
            }
        }
        if (node instanceof NodeModel model) {
            for (var port : model.getInputsById().values()) {
                var source = sourceOf(port);
                if (source != null) sources.add((AbstractNodeModel) source.getNodeModel());
            }
        }
        return sources;
    }

    /** {@code node} and everything that a value of it reaches. */
    public static Set<AbstractNodeModel> fedBy(AbstractNodeModel node) {
        var reached = new LinkedHashSet<AbstractNodeModel>(List.of(node));
        var open = new ArrayList<>(reached);
        for (int i = 0; i < open.size(); i++) {
            for (var consumer : consumers(open.get(i))) {
                if (reached.add(consumer)) open.add(consumer);
            }
        }
        return reached;
    }

    @Nullable
    public static PortModel sourceOf(PortModel input) {
        if (!isValue(input)) return null;
        for (var other : input.getConnectedPorts()) {
            if (other.getNodeModel() instanceof AbstractNodeModel) return other;
        }
        return null;
    }

    /** The modules and sections that use each shared computation, directly or through others. */
    public Map<AbstractNodeModel, Set<AbstractNodeModel>> users() {
        var users = new LinkedHashMap<AbstractNodeModel, Set<AbstractNodeModel>>();
        places.forEach((node, at) -> {
            if (node == at) users.put(node, users(node, new HashSet<>()));
        });
        return users;
    }

    private Set<AbstractNodeModel> users(AbstractNodeModel node, Set<AbstractNodeModel> path) {
        var users = new LinkedHashSet<AbstractNodeModel>();
        if (!path.add(node)) return users;
        for (var consumer : consumers(node)) {
            if (consumer instanceof BlockNodeModel || consumer instanceof ContextNodeModel) users.add(consumer);
            else users.addAll(users(consumer, path));
        }
        return users;
    }

    /**
     * What the one emitter, group or loose section that uses {@code node} is known by: an Initialize or the section
     * itself. Null when several do, or nothing.
     */
    @Nullable
    public ContextNodeModel cardOf(AbstractNodeModel node) {
        var place = placeOf(node);
        return cardOf(place instanceof BlockNodeModel || place instanceof ContextNodeModel ? Set.of(place) : users(place, new HashSet<>()));
    }

    @Nullable
    private ContextNodeModel cardOf(Set<AbstractNodeModel> users) {
        ContextNodeModel card = null;
        for (var user : users) {
            var section = user instanceof BlockNodeModel block ? block.getContextNodeModel() : (ContextNodeModel) user;
            var at = cards.getOrDefault(section, section);
            if (card != null && card != at) return null;
            card = at;
        }
        return card;
    }

    /**
     * @param own    those of a single emitter, group or loose section, by its {@link #cardOf card}
     * @param common those of several
     * @param unused what nothing takes a value from
     */
    public record Shared(Map<ContextNodeModel, List<AbstractNodeModel>> own, List<AbstractNodeModel> common, List<AbstractNodeModel> unused) {
        public List<AbstractNodeModel> of(ContextNodeModel card) {
            return own.getOrDefault(card, List.of());
        }
    }

    public Shared shared() {
        var shared = new Shared(new HashMap<>(), new ArrayList<>(), new ArrayList<>());
        users().forEach((node, users) -> {
            if (users.isEmpty()) {
                shared.unused.add(node);
                return;
            }
            if (!computes(node)) return;
            var card = cardOf(users);
            (card == null ? shared.common : shared.own.computeIfAbsent(card, key -> new ArrayList<>())).add(node);
        });
        return shared;
    }

    /** Whether there is something to work on in {@code node}, rather than a plain value that is read. */
    public static boolean computes(AbstractNodeModel node) {
        return node instanceof NodeModel model && model.getInputsById().values().stream().anyMatch(VFXOutline::isValue);
    }

    /** Whether values go through {@code port}, rather than the flow from one section to the next. */
    public static boolean isValue(PortModel port) {
        return !TypeHandles.EXECUTION_FLOW.equals(port.getDataTypeHandle());
    }
}
