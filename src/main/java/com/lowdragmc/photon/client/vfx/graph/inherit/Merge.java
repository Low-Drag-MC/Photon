package com.lowdragmc.photon.client.vfx.graph.inherit;

import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.ModelState;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.constant.Constant;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.constant.TypeConstant;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.graph.GraphModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.BlockNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.photon.client.vfx.graph.VFXEdits;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline.Emitter;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.block.VFXBlock;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.group.GroupBlock;
import com.lowdragmc.photon.client.vfx.graph.group.GroupEdits;
import com.lowdragmc.photon.client.vfx.graph.group.GroupRef;
import com.lowdragmc.photon.client.vfx.graph.group.VFXGroups;
import com.lowdragmc.photon.client.vfx.graph.inherit.EmitterLink.Part;
import com.lowdragmc.photon.client.vfx.graph.inherit.Inheritance.Parent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.stream.Stream;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2f;

/**
 * Brings an emitter in line with the one it follows. There are three to compare: what the parent is now, what it was
 * the last time, and what the emitter is. Where the last two are the same the emitter takes what the parent has now.
 */
final class Merge {
    /** What a section has besides its settings: the order of its modules, for the first one that of the sections as well. */
    static final String ORDER = "order";

    private final VFXGraph graph;
    private final VFXEdits edits;
    private final ContextNodeModel initialize;
    private final EmitterLink link;
    private final Parent parent;
    private final BiPredicate<UUID, String> reverted;
    private final boolean everything;

    private final Fingerprints theirs;
    private final Fingerprints ours = new Fingerprints(null);
    /** The parts of the parent as the link has them, and what they are here, by their ids. */
    private final Map<UUID, Part> before;
    private final Map<UUID, NodeModel> own = new HashMap<>();
    private final Map<UUID, Map<String, String>> had = new HashMap<>();
    private final Set<UUID> inOrder = new HashSet<>();
    private boolean sectionsInOrder;
    private final Set<NodeModel> added = new HashSet<>();
    /** What the computations of the parent are here. */
    private final Map<AbstractNodeModel, AbstractNodeModel> known = new HashMap<>();

    /**
     * @param reverted   what is taken from the parent whatever it is here, by the id of the part and what of it; null
     *                   for the part as such, which may have been taken out
     * @param everything whether nothing of its own is left
     */
    Merge(VFXGraph graph, ContextNodeModel initialize, Parent parent, BiPredicate<UUID, String> reverted, boolean everything) {
        this.graph = graph;
        this.initialize = initialize;
        this.parent = parent;
        this.reverted = everything ? (id, what) -> true : reverted;
        this.everything = everything;
        edits = new VFXEdits(graph);
        link = Inheritance.linkOf(initialize);
        theirs = new Fingerprints(parent.path());
        before = before(link.parts(), parts(VFXOutline.alone(parent.initialize()), theirs, part -> null));
    }

    // ---- what there is -----------------------------------------------------------------------

    static List<NodeModel> partsOf(Emitter emitter) {
        var parts = new ArrayList<NodeModel>();
        for (var section : emitter.sections()) {
            parts.add(section);
            parts.addAll(section.getBlocks());
        }
        return parts;
    }

    static List<Part> parts(Emitter emitter, Fingerprints fingerprints, Function<NodeModel, NodeModel> own) {
        return partsOf(emitter).stream().map(part -> new Part(part.getUid(), Optional.ofNullable(own.apply(part)).map(NodeModel::getUid),
                part instanceof BlockNodeModel block ? Optional.of(block.getContextNodeModel().getUid()) : Optional.empty(),
                Objects.requireNonNullElse(VFXGraph.nodeOf(part), part).getClass().getSimpleName(), fingerprints.of(part))).toList();
    }

    /** When the parent was made anew, its parts are the ones of the same kind in the same place. */
    private Map<UUID, Part> before(List<Part> linked, List<Part> now) {
        var before = new LinkedHashMap<UUID, Part>();
        linked.forEach(part -> before.put(part.id(), part));
        if (linked.isEmpty() || before.containsKey(parent.initialize().getUid())) return before;
        var places = new HashMap<String, UUID>();
        places(now).forEach((id, place) -> places.put(place, id));
        var renamed = new HashMap<UUID, UUID>();
        places(linked).forEach((id, place) -> renamed.put(id, places.getOrDefault(place, id)));
        before.clear();
        for (var part : linked) {
            var id = renamed.get(part.id());
            before.put(id, new Part(id, part.own(), part.section().map(section -> renamed.getOrDefault(section, section)), part.kind(), part.values()));
        }
        return before;
    }

    private static Map<UUID, String> places(List<Part> parts) {
        var places = new LinkedHashMap<UUID, String>();
        var counts = new HashMap<String, Integer>();
        for (var part : parts) {
            var place = part.section().map(places::get).orElse("") + "/" + part.kind();
            places.put(part.id(), place + counts.merge(place, 1, Integer::sum));
        }
        return places;
    }

    private Emitter emitter() {
        return VFXOutline.of(graph).emitters().stream().filter(emitter -> emitter.initialize() == initialize).findFirst().orElseThrow();
    }

    // ---- merging -----------------------------------------------------------------------------

    /** Whether there was anything to do. */
    boolean run(boolean asked) {
        var from = VFXOutline.alone(parent.initialize());
        var now = parts(from, theirs, part -> null);
        if (!asked && link.id().equals(parent.initialize().getUid()) && link.name().equals(parent.name())
                && link.parts().stream().map(part -> part.owned(Optional.empty())).toList().equals(now)) return false;
        edits.pruning(() -> merge(from));
        return true;
    }

    private void merge(Emitter from) {
        var parts = partsOf(from);
        find();
        if (everything) {
            edits.remove(partsOf(emitter()).stream().filter(part -> part != initialize && !own.containsValue(part)).toList());
            // a module of the parent goes with the section it was moved to
            own.values().removeIf(part -> part instanceof BlockNodeModel module && module.getContextNodeModel() == null);
            had.keySet().retainAll(own.keySet());
        }
        var ids = new HashSet<UUID>();
        parts.forEach(part -> ids.add(part.getUid()));
        var gone = before.values().stream().filter(part -> !ids.contains(part.id())).toList();
        for (var part : gone) {
            if (part.section().isPresent()) drop(part);
        }
        own.put(parent.initialize().getUid(), initialize);
        for (var part : parts) {
            if (part instanceof ContextNodeModel section) addSection(section);
        }
        for (var part : parts) {
            if (part instanceof BlockNodeModel module) addModule(module);
        }
        for (var part : gone) {
            if (part.section().isEmpty()) drop(part);
        }
        for (var part : parts) pair(part);
        for (var part : parts) take(part);
        for (var section : from.sections()) {
            if (own.get(section.getUid()) instanceof ContextNodeModel to) order(section, to);
        }
        orderSections(from);
        VFXGraph.setOption(initialize, InitializeContext.PARENT, new EmitterLink(parent.path(), parent.initialize().getUid(), parent.name(),
                parts(from, theirs, part -> own.get(part.getUid()))));
    }

    private void find() {
        var emitter = emitter();
        var here = new HashMap<UUID, NodeModel>();
        partsOf(emitter).forEach(part -> here.put(part.getUid(), part));
        before.forEach((id, part) -> {
            var model = part.own().map(here::get).orElse(null);
            if (model == null) return;
            own.put(id, model);
            var group = VFXGroups.of(model);
            if (group != null) GroupEdits.point(model, group);
            had.put(id, ours.of(model));
        });
        before.replaceAll((id, part) -> had.containsKey(id) ? part.with(renamed(part.values(), had.get(id))) : part);
        before.forEach((id, part) -> {
            if (part.section().isPresent() || !(own.get(id) instanceof ContextNodeModel section)) return;
            var was = before.values().stream().filter(module -> module.section().equals(Optional.of(id))).map(module -> own.get(module.id())).filter(Objects::nonNull).toList();
            if (reverted.test(id, ORDER) || was.equals(section.getBlocks().stream().filter(own::containsValue).toList())) inOrder.add(id);
        });
        sectionsInOrder = reverted.test(parent.initialize().getUid(), ORDER) || areInOrder(before.values().stream().map(part -> own.get(part.id())), emitter);
    }

    /** @param linked those of the parent in its order, null for what is not here */
    static boolean areInOrder(Stream<NodeModel> linked, Emitter emitter) {
        var theirs = linked.filter(Objects::nonNull).toList();
        return Stream.of(emitter.updates(), emitter.outputs()).allMatch(sections ->
                theirs.stream().filter(sections::contains).toList().equals(sections.stream().filter(theirs::contains).toList()));
    }

    /** With the one input that has another name in {@code has} under that, as when the one of a module group was renamed. */
    static Map<String, String> renamed(Map<String, String> values, Map<String, String> has) {
        var gone = values.keySet().stream().filter(what -> what.startsWith(Fingerprints.INPUT) && !has.containsKey(what)).toList();
        var come = has.keySet().stream().filter(what -> what.startsWith(Fingerprints.INPUT) && !values.containsKey(what)).toList();
        if (gone.size() != 1 || come.size() != 1) return values;
        var renamed = new LinkedHashMap<>(values);
        renamed.put(come.getFirst(), renamed.remove(gone.getFirst()));
        return renamed;
    }

    /** Something the parent has no more. What was changed here stays, as the emitter's own. */
    private void drop(Part part) {
        var model = own.remove(part.id());
        if (model == null || model == initialize) return;
        boolean untouched = part.values().entrySet().stream().allMatch(value -> had.get(part.id()).getOrDefault(value.getKey(), value.getValue()).equals(value.getValue()));
        if (everything || untouched && !(model instanceof ContextNodeModel section && section.getBlockCount() > 0)) edits.remove(List.of(model));
    }

    /** Whether something of the parent that is not here is to be. */
    private boolean isWanted(UUID id) {
        return !before.containsKey(id) || reverted.test(id, null);
    }

    private void addSection(ContextNodeModel section) {
        var id = section.getUid();
        if (own.containsKey(id) || !isWanted(id)) return;
        var made = edits.add(emitter(), VFXContext.of(section).getClass());
        own.put(id, made);
        added.add(made);
    }

    private void addModule(BlockNodeModel module) {
        var id = module.getUid();
        var at = module.getContextNodeModel().getUid();
        if (!(own.get(at) instanceof ContextNodeModel section)) {
            // it was moved to a section that is not here
            if (own.containsKey(id) && !before.get(id).section().equals(Optional.of(at))) drop(before.get(id));
            return;
        }
        if (!(own.get(id) instanceof BlockNodeModel model)) {
            if (!isWanted(id) && !added.contains(section) || !(VFXGraph.nodeOf(module) instanceof VFXBlock block)) return;
            var made = edits.add(section, block.getClass(), -1);
            own.put(id, made);
            added.add(made);
            return;
        }
        var was = before.get(id).section().map(own::get).orElse(null);
        boolean moved = !before.get(id).section().equals(Optional.of(at)) && model.getContextNodeModel() == was;
        if (model.getContextNodeModel() == section || !moved && !reverted.test(at, ORDER)) return;
        var made = edits.move(model, section, -1);
        own.put(id, made);
        added.add(made);
    }

    // ---- settings ----------------------------------------------------------------------------

    /** Finds out which computations here are which of the parent, from what is the same. */
    private void pair(NodeModel part) {
        var model = own.get(part.getUid());
        var has = had.get(part.getUid());
        if (model == null || has == null) return;
        theirs.of(part).forEach((what, value) -> {
            if (!what.startsWith(Fingerprints.INPUT) || !value.equals(has.get(what))) return;
            var name = what.substring(Fingerprints.INPUT.length());
            pair(part.getInputsById().get(name), model.getInputsById().get(name));
        });
    }

    private void pair(@Nullable PortModel their, @Nullable PortModel our) {
        var from = their == null ? null : Fingerprints.sourceOf(their);
        var to = our == null ? null : Fingerprints.sourceOf(our);
        if (from == null || to == null || known.putIfAbsent((AbstractNodeModel) from.getNodeModel(), (AbstractNodeModel) to.getNodeModel()) != null) return;
        if (!(from.getNodeModel() instanceof NodeModel feeding) || !(to.getNodeModel() instanceof NodeModel here)) return;
        feeding.getInputsById().forEach((name, port) -> pair(port, here.getInputsById().get(name)));
    }

    private void take(NodeModel part) {
        var model = own.get(part.getUid());
        if (model == null) return;
        var now = theirs.of(part);
        var has = had.get(part.getUid());
        var was = before.containsKey(part.getUid()) ? before.get(part.getUid()).values() : Map.<String, String>of();
        BiPredicate<String, Constant> follows = (what, constant) -> {
            if (!now.containsKey(what)) return false;
            // it was only made now, or the setting appeared with another one
            if (has == null || !has.containsKey(what)) return true;
            if (now.get(what).equals(has.get(what))) return false;
            return reverted.test(part.getUid(), what) || (was.containsKey(what) ? was.get(what).equals(has.get(what)) : isDefault(constant));
        };
        if (follows.test(Fingerprints.STATE, null)) model.setState(part.getState() == ModelState.DISABLED ? ModelState.DISABLED : ModelState.ENABLED);
        if (follows.test(Fingerprints.NAME, null)) model.setName(part.getName());
        for (var option : part.getNodeOptions()) {
            var to = model.getNodeOptions().stream().filter(other -> other.id.equals(option.id)).findFirst().map(other -> other.portModel.getEmbeddedValue()).orElse(null);
            if (to == null || !follows.test(Fingerprints.OPTION + option.id, to)) continue;
            if (option.id.equals(GroupBlock.GROUP) && VFXGraph.nodeOf(part) instanceof GroupBlock block) to.setValue(shared(block.ref()));
            else copy(option.portModel.getEmbeddedValue(), to);
            model.defineNode();
        }
        for (var name : List.copyOf(part.getInputsById().keySet())) {
            var to = model.getInputsById().get(name);
            if (to != null && Fingerprints.isSetting(to) && follows.test(Fingerprints.INPUT + name, Fingerprints.sourceOf(to) == null ? to.getEmbeddedValue() : null)) join(part.getInputsById().get(name), to);
        }
    }

    private GroupRef shared(GroupRef ref) {
        return ref.vfxGraph() != null ? ref : new GroupRef(parent.path(), ref.id(), ref.name(), ref.inputs());
    }

    private static boolean isDefault(@Nullable Constant constant) {
        return constant instanceof TypeConstant set && set.getDefaultValue() != null && set.getDefaultValue().equals(set.getValue());
    }

    private static void copy(@Nullable Constant from, @Nullable Constant to) {
        if (from == null || to == null || !from.getTypeHandle().equals(to.getTypeHandle())) return;
        var saved = TypeConstant.serializeConstant(from, Platform.getFrozenRegistry());
        saved.remove("defaultValue");
        TypeConstant.deserializeIntoConstant(to, saved);
    }

    private void join(PortModel from, PortModel to) {
        var source = Fingerprints.sourceOf(from);
        var fed = source == null ? null : here(source);
        graph.graphModel.deleteWires(List.copyOf(to.getConnectedWires()));
        copy(from.getEmbeddedValue(), to.getEmbeddedValue());
        if (fed != null) graph.graphModel.createWire(to, fed);
    }

    /** The output of the same computation in this graph. */
    @Nullable
    private PortModel here(PortModel output) {
        var node = (AbstractNodeModel) output.getNodeModel();
        if (!known.containsKey(node)) {
            var tag = node.getGraphModel().copyElements(List.of(node), Platform.getFrozenRegistry()).tag();
            var made = graph.graphModel.pasteElementsWithMap(new GraphModel.CopyPasteData(tag, Platform.getFrozenRegistry()), new Vector2f()).oldToNewNodeMap().get(node.getUid());
            known.put(node, made);
            if (node instanceof NodeModel from && made instanceof NodeModel to) {
                from.getInputsById().forEach((name, port) -> {
                    var input = to.getInputsById().get(name);
                    var source = input == null ? null : Fingerprints.sourceOf(port);
                    var fed = source == null ? null : here(source);
                    if (fed != null) graph.graphModel.createWire(input, fed);
                });
            }
        }
        return known.get(node) instanceof NodeModel model ? model.getOutputsById().get(output.getUniqueName()) : null;
    }

    // ---- order -------------------------------------------------------------------------------

    private void order(ContextNodeModel from, ContextNodeModel to) {
        var wanted = from.getBlocks().stream().map(module -> own.get(module.getUid())).filter(module -> module instanceof BlockNodeModel block && block.getContextNodeModel() == to).toList();
        var order = merged(to.getBlocks(), wanted, added, inOrder.contains(from.getUid()));
        for (int i = 0; i < order.size(); i++) {
            int at = to.indexOf((BlockNodeModel) order.get(i));
            if (at != i) to.moveBlock(at, i);
        }
    }

    private void orderSections(Emitter from) {
        var emitter = emitter();
        var updates = ordered(emitter.updates(), from.updates());
        var outputs = ordered(emitter.outputs(), from.outputs());
        if (!updates.equals(emitter.updates()) || !outputs.equals(emitter.outputs())) edits.order(emitter, updates, outputs);
    }

    private List<ContextNodeModel> ordered(List<ContextNodeModel> sections, List<ContextNodeModel> from) {
        var wanted = from.stream().map(section -> own.get(section.getUid())).filter(section -> section != null && sections.contains(section)).toList();
        return merged(sections, wanted, added, sectionsInOrder).stream().map(ContextNodeModel.class::cast).toList();
    }

    /**
     * @param theirs those of {@code ours} that are the parent's, in its order
     * @param follow whether to take that order; otherwise only what was added finds its place by it
     */
    static List<NodeModel> merged(Collection<? extends NodeModel> ours, List<? extends NodeModel> theirs, Set<? extends NodeModel> added, boolean follow) {
        var order = new ArrayList<NodeModel>();
        if (follow) {
            order.addAll(theirs);
            NodeModel last = null;
            for (var part : ours) {
                if (!theirs.contains(part)) order.add(order.indexOf(last) + 1, part);
                last = part;
            }
        } else {
            order.addAll(ours);
            order.removeIf(added::contains);
            NodeModel last = null;
            for (var part : theirs) {
                if (added.contains(part)) order.add(order.indexOf(last) + 1, part);
                last = part;
            }
        }
        return order;
    }
}
