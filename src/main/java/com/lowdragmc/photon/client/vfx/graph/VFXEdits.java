package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.BlockNode;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.GraphElementModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.ModelState;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.graph.GraphModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.BlockNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.CustomBlockNodeModelImpl;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ICustomNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.wire.WireModel;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline.Emitter;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.InheritBlock;
import com.lowdragmc.photon.client.vfx.graph.block.LiquidBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionMeshBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionPieceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionRowsBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VFXBlock;
import com.lowdragmc.photon.client.vfx.graph.context.EventContext;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputEventContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SimulationStageContext;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.group.GroupBlock;
import com.lowdragmc.photon.client.vfx.graph.group.GroupContext;
import com.lowdragmc.photon.client.vfx.graph.group.GroupEdits;
import com.lowdragmc.photon.client.vfx.graph.group.GroupRef;
import com.lowdragmc.photon.client.vfx.graph.group.VFXGroups.Group;
import com.lowdragmc.photon.client.vfx.graph.group.VFXGroups;
import com.lowdragmc.photon.client.vfx.graph.inherit.Inheritance;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2f;

/** Changes to a graph in terms of its emitters and modules. Whatever only served what is removed goes with it. */
public final class VFXEdits {
    private final VFXGraph graph;
    private final GraphModel model;

    public VFXEdits(VFXGraph graph) {
        this.graph = graph;
        this.model = graph.graphModel;
    }

    // ---- sections ----------------------------------------------------------------------------

    public ContextNodeModel add(Emitter emitter, Class<? extends VFXContext> type) {
        var added = graph.addContext(type, emitter.initialize().getPosition().x, emitter.initialize().getPosition().y);
        var updates = new ArrayList<>(emitter.updates());
        var outputs = new ArrayList<>(emitter.outputs());
        if (OutputContext.class.isAssignableFrom(type)) {
            outputs.add(added);
        } else if (SimulationStageContext.class.isAssignableFrom(type)) {
            updates.add(added);
        } else if (UpdateContext.class.isAssignableFrom(type)) {
            updates.addFirst(added);
        } else {
            graph.flow(added, emitter.initialize());
            return added;
        }
        chain(emitter.initialize(), updates, outputs);
        return added;
    }

    /** The outputs draw what is there after the last update. */
    private void chain(ContextNodeModel initialize, List<ContextNodeModel> updates, List<ContextNodeModel> outputs) {
        var own = new HashSet<AbstractNodeModel>(updates);
        own.add(initialize);
        for (var section : updates) release(section, own);
        for (var section : outputs) release(section, own);
        var last = initialize;
        for (var section : updates) {
            graph.flow(last, section);
            last = section;
        }
        for (var section : outputs) graph.flow(last, section);
    }

    /** An output can be another emitter's as well, and stays that. */
    private void release(ContextNodeModel section, Set<AbstractNodeModel> from) {
        model.deleteWires(section.getInputsById().get(VFXContext.FLOW_IN).getConnectedWires().stream()
                .filter(wire -> wire.getFromPort() == null || from.contains(wire.getFromPort().getNodeModel())).toList());
    }

    public void remove(Emitter emitter, ContextNodeModel section) {
        if (section == emitter.initialize()) {
            remove(emitter);
            return;
        }
        boolean shared = usedByOthers(emitter).contains(section);
        pruning(() -> {
            var updates = new ArrayList<>(emitter.updates());
            var outputs = new ArrayList<>(emitter.outputs());
            if (shared) detach(emitter, section);
            if (updates.remove(section)) chain(emitter.initialize(), updates, outputs);
            if (!shared) model.deleteNode(section, true, true);
        });
    }

    private Set<ContextNodeModel> usedByOthers(Emitter emitter) {
        var used = new HashSet<ContextNodeModel>();
        for (var other : VFXOutline.of(graph).emitters()) {
            if (other.initialize() != emitter.initialize()) used.addAll(VFXOutline.alone(other.initialize()).sections());
        }
        return used;
    }

    /** Leaves {@code section} to the other emitters that have it. */
    private void detach(Emitter emitter, ContextNodeModel section) {
        if (emitter.sources().contains(section)) {
            model.deleteWires(section.getOutputsById().get(VFXContext.FLOW_OUT).getConnectedWires().stream()
                    .filter(wire -> wire.getToPort() != null && wire.getToPort().getNodeModel() == emitter.initialize()).toList());
        } else {
            var own = new HashSet<AbstractNodeModel>(emitter.updates());
            own.add(emitter.initialize());
            release(section, own);
        }
    }

    public void move(Emitter emitter, ContextNodeModel stage, int by) {
        var updates = new ArrayList<>(emitter.updates());
        int from = updates.indexOf(stage), to = from + by;
        if (!canMove(emitter, stage, by)) return;
        updates.remove(from);
        updates.add(to, stage);
        chain(emitter.initialize(), updates, emitter.outputs());
    }

    public static boolean canMove(Emitter emitter, ContextNodeModel stage, int by) {
        int from = emitter.updates().indexOf(stage), to = from + by;
        return from >= 0 && to >= 0 && to < emitter.updates().size() && isStage(stage) && isStage(emitter.updates().get(to));
    }

    /** Puts all the updates and outputs there are in the order given. */
    public void order(Emitter emitter, List<ContextNodeModel> updates, List<ContextNodeModel> outputs) {
        chain(emitter.initialize(), updates, outputs);
    }

    private static boolean isStage(ContextNodeModel section) {
        return VFXContext.of(section) instanceof SimulationStageContext;
    }

    /** Whether {@code section} can become one of {@code emitter}. */
    public static boolean takes(Emitter emitter, ContextNodeModel section) {
        var context = VFXContext.of(section);
        if (emitter.isGrid() && (context instanceof SpawnContext || context instanceof EventContext)) return false;
        return isSection(section) && (isStage(section) || !(context instanceof UpdateContext) || takesUpdate(emitter));
    }

    /** Other than an Initialize, which makes an emitter, and an event for code, which belongs to none. */
    public static boolean isSection(ContextNodeModel model) {
        var context = VFXContext.of(model);
        return context instanceof OutputContext || context instanceof UpdateContext || context instanceof SpawnContext || context instanceof EventContext;
    }

    /** One Update is all there can be: each moves the particles on. */
    public static boolean takesUpdate(Emitter emitter) {
        return emitter.updates().stream().allMatch(VFXEdits::isStage);
    }

    public void attach(Emitter emitter, ContextNodeModel loose) {
        if (!takes(emitter, loose)) return;
        var context = VFXContext.of(loose);
        var updates = new ArrayList<>(emitter.updates());
        var outputs = new ArrayList<>(emitter.outputs());
        if (context instanceof OutputContext) outputs.add(loose);
        else if (context instanceof SimulationStageContext) updates.add(loose);
        else if (context instanceof UpdateContext) updates.addFirst(loose);
        else graph.flow(loose, emitter.initialize());
        chain(emitter.initialize(), updates, outputs);
    }

    // ---- emitters ----------------------------------------------------------------------------

    public void remove(Emitter emitter) {
        var sections = emitter.sections();
        sections.removeAll(usedByOthers(emitter));
        pruning(() -> model.deleteNodes(sections, true, true));
    }

    public String freeName(String wanted) {
        var taken = new HashSet<String>();
        for (var node : model.getNodeModels()) {
            if (VFXContext.of(node) instanceof InitializeContext context) taken.add(context.name());
        }
        return free(wanted, "emitter", taken);
    }

    public String freeVariableName(String wanted) {
        var taken = new HashSet<String>();
        for (var variable : model.getGraphVariableModels()) {
            if (variable != null) taken.add(variable.getName());
        }
        return free(wanted, "value", taken);
    }

    public String freeGroupName(String wanted) {
        var taken = new HashSet<String>();
        for (var node : model.getNodeModels()) {
            if (VFXContext.of(node) instanceof GroupContext context) taken.add(context.name());
        }
        return free(wanted, "group", taken);
    }

    private static String free(String wanted, String fallback, Set<String> taken) {
        var base = wanted.isBlank() ? fallback : wanted.replaceAll("\\s*\\d+$", "");
        if (!taken.contains(wanted) && !wanted.isBlank()) return wanted;
        for (int i = wanted.isBlank() ? 1 : 2; ; i++) {
            if (!taken.contains(base + " " + i)) return base + " " + i;
        }
    }

    // ---- modules -----------------------------------------------------------------------------

    public BlockNodeModel add(ContextNodeModel section, Class<? extends BlockNode> type, int index) {
        var block = (BlockNodeModel) graph.addBlock(section, type);
        if (index >= 0) section.moveBlock(section.getBlockCount() - 1, Math.min(index, section.getBlockCount() - 1));
        return block;
    }

    public static boolean fits(BlockNodeModel module, ContextNodeModel section) {
        var context = VFXContext.of(section);
        return context != null && VFXGroups.takes(context, module);
    }

    /** Puts it before what is at {@code index} now. In another section it becomes a new model under the same id. */
    public BlockNodeModel move(BlockNodeModel module, ContextNodeModel to, int index) {
        var from = module.getContextNodeModel();
        if (from == to) {
            int at = to.indexOf(module);
            to.moveBlock(at, Math.clamp(index > at ? index - 1 : index, 0, to.getBlockCount() - 1));
            return module;
        }
        record Joint(String port, boolean input, PortModel other) {
        }
        var joints = new ArrayList<Joint>();
        for (var wire : module.getConnectedWires()) {
            boolean input = wire.getToPort() != null && wire.getToPort().getNodeModel() == module;
            var own = input ? wire.getToPort() : wire.getFromPort();
            var other = input ? wire.getFromPort() : wire.getToPort();
            if (own != null && other != null) joints.add(new Joint(own.getUniqueName(), input, other));
        }
        var saved = module.serializeNBT(Platform.getFrozenRegistry());
        var type = ((ICustomNodeModel) module).getNode().getClass();
        from.removeBlock(module);
        var moved = new CustomBlockNodeModelImpl();
        moved.setGraphModel(model);
        moved.deserializeNBT(Platform.getFrozenRegistry(), saved);
        moved.initCustomNode(model.findNodeByClassName(type.getName()));
        to.insertBlock(moved, index);
        moved.defineNode();
        for (var joint : joints) {
            var own = (joint.input ? moved.getInputsById() : moved.getOutputsById()).get(joint.port);
            if (own != null) model.createWire(joint.input ? own : joint.other, joint.input ? joint.other : own);
        }
        return moved;
    }

    // ---- anything ----------------------------------------------------------------------------

    /** An Initialize stands for its whole emitter. */
    public void remove(Collection<? extends GraphElementModel> elements) {
        pruning(() -> {
            for (var element : List.copyOf(elements)) {
                // one that was removed before may have taken it along
                if (element instanceof BlockNodeModel module) {
                    if (module.getContextNodeModel() != null) module.getContextNodeModel().removeBlock(module);
                } else if (model.getModel(element.getUid()) == element) {
                    var outline = VFXOutline.of(graph);
                    var emitter = outline.emitters().stream().filter(other -> element instanceof ContextNodeModel && other.sections().contains(element)).findFirst().orElse(null);
                    if (emitter != null) {
                        remove(emitter, (ContextNodeModel) element);
                    } else {
                        var gone = new ArrayList<GraphElementModel>(List.of(element));
                        if (element instanceof AbstractNodeModel node) gone.addAll(outline.nodesOf(node));
                        model.deleteElements(gone);
                    }
                }
            }
        });
    }

    // ---- what sets them off ------------------------------------------------------------------

    /** Whether the particles of {@code trigger} bring those of {@code target}, an emitter's Initialize or an Output Event. */
    public static boolean setsOff(NodeModel trigger, ContextNodeModel target) {
        return trigger.getOutputsById().get(TriggerBlock.EVENT).getConnectedWires().stream().anyMatch(wire -> wire.getToPort() != null && wire.getToPort().getNodeModel() == target);
    }

    public void setOff(NodeModel trigger, ContextNodeModel target, boolean on) {
        var event = trigger.getOutputsById().get(TriggerBlock.EVENT);
        if (on == setsOff(trigger, target)) return;
        if (on) model.createWire(target.getInputsById().get(VFXContext.FLOW_IN), event);
        else model.deleteWires(event.getConnectedWires().stream().filter(wire -> wire.getToPort() != null && wire.getToPort().getNodeModel() == target).toList());
    }

    /** All that {@code trigger} could set off. */
    public List<ContextNodeModel> targets() {
        var targets = new ArrayList<ContextNodeModel>();
        for (var emitter : VFXOutline.of(graph).emitters()) {
            if (!emitter.isGrid()) targets.add(emitter.initialize());
        }
        for (var node : model.getNodeModels()) {
            if (node instanceof ContextNodeModel context && VFXContext.of(context) instanceof OutputEventContext) targets.add(context);
        }
        return targets;
    }

    /** From here on only {@code trigger} brings particles of a new emitter, and no spawner it came with. */
    public void leaveTo(NodeModel trigger, ContextNodeModel initialize) {
        var emitter = VFXOutline.of(graph).emitters().stream().filter(other -> other.initialize() == initialize).findFirst().orElse(null);
        if (emitter == null || emitter.isGrid()) return;
        for (var source : List.copyOf(emitter.sources())) remove(emitter, source);
        setOff(trigger, initialize, true);
        startAtSource(initialize);
        if (emitter.outputs().stream().anyMatch(output -> VFXContext.of(output) instanceof RibbonOutputContext)) trailBehind(trigger, initialize);
    }

    /** Where its modules put particles is seen from the one that sets them off, no longer from the object. */
    private void startAtSource(ContextNodeModel initialize) {
        var places = new ArrayList<NodeModel>();
        for (var block : initialize.getBlocks()) {
            if (!(VFXGraph.nodeOf(block) instanceof VFXBlock module)) continue;
            boolean about = VFXAttributes.POSITION.name().equals(VFXContext.optionOf(block, AttributeOption.ATTRIBUTE, String.class, null));
            if (module instanceof InheritBlock && about) return;
            if (module instanceof PositionShapeBlock || module instanceof PositionMeshBlock || module instanceof PositionRowsBlock || module instanceof PositionPieceBlock
                    || module instanceof SetAttributeBlock.Position || module instanceof SetAttributeBlock && about) places.add(block);
        }
        for (var place : places) {
            if (Composition.OVERWRITE.equals(VFXContext.optionOf(place, Composition.OPTION, String.class, Composition.OVERWRITE))) VFXGraph.setOption(place, Composition.OPTION, Composition.ADD);
        }
        VFXGraph.setOption(add(initialize, InheritBlock.class, 0), AttributeOption.ATTRIBUTE, VFXAttributes.POSITION.name());
    }

    /** One ribbon for each of those that set them off, in place of one through all of them. */
    private void trailBehind(NodeModel trigger, ContextNodeModel initialize) {
        if (((InitializeContext) VFXContext.of(initialize)).perStrip() > 0) return;
        for (var block : initialize.getBlocks()) {
            if (VFXAttributes.STRIP_INDEX.name().equals(VFXContext.optionOf(block, AttributeOption.ATTRIBUTE, String.class, null))) return;
        }
        var source = graph.addNode(GetAttributeNode.class, initialize.getPosition().x - 300, initialize.getPosition().y);
        VFXGraph.setOption(source, AttributeOption.ATTRIBUTE, VFXAttributes.PARTICLE_ID.name());
        VFXGraph.setOption(source, GetAttributeNode.FROM, GetAttributeNode.SOURCE);
        var strip = add(initialize, SetAttributeBlock.Any.class, 1);
        VFXGraph.setOption(strip, AttributeOption.ATTRIBUTE, VFXAttributes.STRIP_INDEX.name());
        graph.connect(source, GetAttributeNode.VALUE, strip, "value");
        // a single moment does not make a line
        if (!List.of(TriggerBlock.DEATH, TriggerBlock.BIRTH, TriggerBlock.COLLISION).contains(VFXContext.optionOf(trigger, TriggerBlock.WHEN, String.class, TriggerBlock.DEATH))) return;
        VFXGraph.setOption(trigger, TriggerBlock.WHEN, TriggerBlock.OVER_DISTANCE);
        VFXGraph.setInput(trigger, "rate", 8f);
    }

    // ---- what feeds them ---------------------------------------------------------------------

    public void release(PortModel input) {
        pruning(() -> model.deleteWires(List.copyOf(input.getConnectedWires())));
    }

    public void feed(PortModel input, PortModel output) {
        pruning(() -> {
            model.deleteWires(List.copyOf(input.getConnectedWires()));
            model.createWire(input, output);
        });
    }

    /** Also deletes what nothing uses any more because of {@code change}; what was unused before stays. */
    public void pruning(Runnable change) {
        var before = unused();
        change.run();
        var after = unused();
        after.removeAll(before);
        if (!after.isEmpty()) model.deleteNodes(after, true, true);
    }

    private Set<AbstractNodeModel> unused() {
        var outline = VFXOutline.of(graph);
        var unused = new LinkedHashSet<AbstractNodeModel>();
        outline.users().forEach((place, users) -> {
            if (!users.isEmpty()) return;
            unused.add(place);
            unused.addAll(outline.nodesOf(place));
        });
        return unused;
    }

    // ---- copies ------------------------------------------------------------------------------

    public enum Kind {
        EMITTERS, SECTIONS, MODULES, COMPUTATIONS
    }

    /**
     * @param own      what was copied with what only it uses
     * @param whole    the same with everything it uses, for a graph that does not have the rest
     * @param links    the wires from the rest into {@code own}
     * @param triggers those from modules in it to emitters and events that are not
     * @param groups   the module groups of the graph that it uses, for one that does not have them
     */
    public record Copy(Kind kind, CompoundTag own, CompoundTag whole, ListTag links, ListTag triggers, Map<UUID, Copy> groups,
                       Map<UUID, Map<UUID, Vector2f>> canvases) {
        /** Without anything in common with what it is a copy of. */
        public Copy alone() {
            return new Copy(kind, whole, whole, new ListTag(), triggers, groups, canvases);
        }
    }

    public Copy copy(Collection<Emitter> emitters) {
        var sections = new ArrayList<ContextNodeModel>();
        for (var emitter : emitters) sections.addAll(emitter.sections());
        return copy(Kind.EMITTERS, sections, null, List.of());
    }

    public Copy copySections(Collection<ContextNodeModel> chosen) {
        var sections = sections(VFXOutline.of(graph));
        sections.retainAll(chosen);
        return copy(Kind.SECTIONS, sections, null, List.of());
    }

    private static List<ContextNodeModel> sections(VFXOutline outline) {
        var sections = new ArrayList<ContextNodeModel>();
        for (var emitter : outline.emitters()) sections.addAll(emitter.sections());
        sections.addAll(outline.loose());
        return sections;
    }

    /** @param shared places of their own, see {@link VFXOutline} */
    public Copy copyComputations(Collection<AbstractNodeModel> shared) {
        return copy(Kind.COMPUTATIONS, List.of(), null, shared);
    }

    public Copy copyModules(Collection<? extends BlockNodeModel> modules) {
        var sections = sections(VFXOutline.of(graph));
        sections.removeIf(section -> section.getBlocks().stream().noneMatch(modules::contains));
        return copy(Kind.MODULES, sections, Set.copyOf(modules), List.of());
    }

    private Copy copy(Kind kind, List<ContextNodeModel> sections, @Nullable Set<BlockNodeModel> only, Collection<AbstractNodeModel> computations) {
        var groups = new LinkedHashSet<ContextNodeModel>();
        for (var section : sections) {
            for (var block : section.getBlocks()) {
                if (only == null || only.contains(block)) groupsOf(block, groups);
            }
        }
        var definitions = new HashMap<UUID, Copy>();
        for (var group : groups) definitions.put(group.getUid(), copy(Kind.SECTIONS, List.of(group), null, List.of(), Map.of()));
        return copy(kind, sections, only, computations, definitions);
    }

    private static void groupsOf(BlockNodeModel block, Set<ContextNodeModel> groups) {
        var group = VFXGroups.of(block);
        if (group != null && group.path() == null && groups.add(group.model())) group.model().getBlocks().forEach(inner -> groupsOf(inner, groups));
    }

    private Copy copy(Kind kind, List<ContextNodeModel> sections, @Nullable Set<BlockNodeModel> only, Collection<AbstractNodeModel> computations,
                      Map<UUID, Copy> groups) {
        var outline = VFXOutline.of(graph);
        var places = new LinkedHashSet<AbstractNodeModel>();
        for (var section : sections) {
            if (only == null) places.add(section);
            for (var block : section.getBlocks()) {
                if (only == null || only.contains(block)) places.add(block);
            }
        }
        var own = new LinkedHashSet<AbstractNodeModel>();
        for (var place : places) own.addAll(outline.nodesOf(place));
        for (var place : computations) {
            own.add(place);
            own.addAll(outline.nodesOf(place));
        }
        outline.users().forEach((shared, users) -> {
            if (users.isEmpty() || !places.containsAll(users)) return;
            own.add(shared);
            own.addAll(outline.nodesOf(shared));
        });
        var links = new ListTag();
        var all = new LinkedHashSet<>(own);
        var open = new ArrayList<AbstractNodeModel>(own);
        open.addAll(places);
        for (int i = 0; i < open.size(); i++) {
            var node = open.get(i);
            if (!(node instanceof NodeModel wired)) continue;
            for (var port : wired.getInputsById().values()) {
                var source = VFXOutline.sourceOf(port);
                if (source == null) continue;
                var from = (AbstractNodeModel) source.getNodeModel();
                if (!own.contains(from) && (own.contains(node) || places.contains(node))) {
                    var link = new CompoundTag();
                    link.putUUID("from", from.getUid());
                    link.putString("output", source.getUniqueName());
                    link.putUUID("to", node.getUid());
                    link.putString("input", port.getUniqueName());
                    links.add(link);
                }
                if (all.add(from)) open.add(from);
            }
        }
        var triggers = new ListTag();
        for (var place : places) {
            if (!TriggerBlock.is(place)) continue;
            for (var target : ((NodeModel) place).getOutputsById().get(TriggerBlock.EVENT).getConnectedPorts()) {
                if (!(target.getNodeModel() instanceof ContextNodeModel set) || only == null && sections.contains(set)) continue;
                var link = new CompoundTag();
                link.putUUID("from", place.getUid());
                link.putUUID("to", set.getUid());
                triggers.add(link);
            }
        }
        var canvases = new HashMap<UUID, Map<UUID, Vector2f>>();
        for (var place : places) {
            var canvas = ((VFXGraphModel) model).getCanvases().get(place.getUid());
            if (canvas != null) canvases.put(place.getUid(), Map.copyOf(canvas));
        }
        return new Copy(kind, tag(sections, own, only), tag(sections, all, only), links, triggers, groups, canvases);
    }

    private CompoundTag tag(List<ContextNodeModel> sections, Collection<AbstractNodeModel> nodes, @Nullable Set<BlockNodeModel> only) {
        var elements = new ArrayList<GraphElementModel>(sections);
        elements.addAll(nodes);
        var tag = model.copyElements(elements, Platform.getFrozenRegistry()).tag();
        if (only == null) return tag;
        var kept = new HashSet<UUID>();
        only.forEach(block -> kept.add(block.getUid()));
        for (var node : tag.getList("nodes", Tag.TAG_COMPOUND)) thinOut((CompoundTag) node, kept);
        return tag;
    }

    /** The blocks can be at any depth of a saved context. */
    private static void thinOut(CompoundTag tag, Set<UUID> kept) {
        for (var key : tag.getAllKeys()) {
            if (key.equals("blocks") && tag.get(key) instanceof ListTag blocks) {
                blocks.removeIf(block -> !(block instanceof CompoundTag saved) || !kept.contains(UUID.fromString(saved.getString("uid"))));
            } else if (tag.get(key) instanceof CompoundTag inner) {
                thinOut(inner, kept);
            }
        }
    }

    /**
     * @param at     where the topmost and leftmost of the emitters goes; null to leave them where they were
     * @param wanted what to call them; null for what they were called
     */
    public List<ContextNodeModel> pasteEmitters(Copy copy, @Nullable Vector2f at, @Nullable String wanted) {
        var names = new ArrayList<ContextNodeModel>();
        float left = Float.MAX_VALUE, top = Float.MAX_VALUE;
        for (var node : paste(copy, null).values()) {
            if (!(node instanceof ContextNodeModel section) || !(VFXContext.of(section) instanceof InitializeContext)) continue;
            names.add(section);
            left = Math.min(left, section.getPosition().x);
            top = Math.min(top, section.getPosition().y);
        }
        for (var initialize : names) {
            var context = (InitializeContext) VFXContext.of(initialize);
            var name = wanted == null ? context.name() : wanted;
            VFXGraph.setOption(initialize, InitializeContext.NAME, "");
            VFXGraph.setOption(initialize, InitializeContext.NAME, freeName(name));
            if (at != null) initialize.setPosition(new Vector2f(initialize.getPosition()).sub(left, top).add(at));
        }
        return names;
    }

    /** @param into what they become sections of, as far as it takes them; null to leave them loose */
    public List<ContextNodeModel> pasteSections(Copy copy, @Nullable ContextNodeModel into, Vector2f at) {
        return pasteSections(copy, into, at, null);
    }

    /** @param from the library graph it was copied from, to go on using its module groups where they are */
    public List<ContextNodeModel> pasteSections(Copy copy, @Nullable ContextNodeModel into, Vector2f at, @Nullable IResourcePath from) {
        var pasted = new ArrayList<ContextNodeModel>();
        for (var node : paste(copy, from).values()) {
            if (node instanceof ContextNodeModel section) pasted.add(section);
        }
        for (var section : pasted) {
            section.setPosition(new Vector2f(at));
            for (var emitter : VFXOutline.of(graph).emitters()) {
                if (emitter.initialize() == into && !emitter.sections().contains(section)) attach(emitter, section);
            }
        }
        return pasted;
    }

    public List<AbstractNodeModel> pasteComputations(Copy copy) {
        return List.copyOf(paste(copy, null).values());
    }

    /** Those that cannot be in {@code section} are left out. */
    public List<BlockNodeModel> pasteModules(Copy copy, ContextNodeModel section, int index) {
        return pasteModules(copy, section, index, null);
    }

    /** @param left what had no place there, by its title */
    public record Pasted(List<BlockNodeModel> modules, List<Component> left) {
    }

    /**
     * Each goes where it was: into the section of {@code into} that is of the same kind, or else into another one that
     * takes it. What comes from one section alone goes into {@code chosen} if it can.
     *
     * @param chosen at {@code index}; an Initialize stands for the whole emitter
     */
    public Pasted pasteModules(Copy copy, Emitter into, ContextNodeModel chosen, int index) {
        var pasted = new ArrayList<BlockNodeModel>();
        var left = new ArrayList<Component>();
        var carriers = paste(copy, null).values().stream().filter(ContextNodeModel.class::isInstance).map(ContextNodeModel.class::cast).toList();
        boolean one = carriers.size() == 1 && chosen != into.initialize();
        int at = index < 0 ? chosen.getBlockCount() : index;
        for (var carrier : carriers) {
            for (var block : List.copyOf(carrier.getBlocks())) {
                var section = one && fits(block, chosen) ? chosen : like(carrier, chosen, into, block);
                if (section == null) left.add(block.getTitle());
                else pasted.add(move(block, section, section == chosen ? at++ : section.getBlockCount()));
            }
        }
        pruning(() -> model.deleteNodes(carriers, true, true));
        return new Pasted(pasted, left);
    }

    @Nullable
    private static ContextNodeModel like(ContextNodeModel carrier, ContextNodeModel chosen, Emitter into, BlockNodeModel block) {
        var kind = VFXContext.of(carrier);
        var sections = new ArrayList<>(into.sections());
        sections.remove(chosen);
        sections.addFirst(chosen);
        ContextNodeModel other = null;
        for (var section : sections) {
            var context = VFXContext.of(section);
            if (kind == null || context == null || context.stage() != kind.stage() || !fits(block, section)) continue;
            if (context.getClass() == kind.getClass()) return section;
            if (other == null) other = section;
        }
        return other;
    }

    /** @param from the library graph it was copied from, to go on using its module groups where they are */
    public List<BlockNodeModel> pasteModules(Copy copy, ContextNodeModel section, int index, @Nullable IResourcePath from) {
        var pasted = new ArrayList<BlockNodeModel>();
        var carriers = new ArrayList<ContextNodeModel>();
        for (var node : paste(copy, from).values()) {
            if (node instanceof ContextNodeModel carrier) carriers.add(carrier);
        }
        int at = index < 0 ? section.getBlockCount() : index;
        for (var carrier : carriers) {
            for (var block : List.copyOf(carrier.getBlocks())) {
                if (fits(block, section)) pasted.add(move(block, section, at++));
            }
        }
        pruning(() -> model.deleteNodes(carriers, true, true));
        return pasted;
    }

    /** @return the new nodes in the order they were copied in, by the ids of the old ones */
    private Map<UUID, AbstractNodeModel> paste(Copy copy, @Nullable IResourcePath from) {
        boolean here = true;
        for (var link : copy.links) here &= model.getModel(((CompoundTag) link).getUUID("from")) instanceof NodeModel;
        var data = new GraphModel.CopyPasteData((here ? copy.own : copy.whole).copy(), Platform.getFrozenRegistry());
        var pasted = model.pasteElementsWithMap(data, new Vector2f()).oldToNewNodeMap();
        var made = new LinkedHashMap<UUID, AbstractNodeModel>();
        for (var saved : data.tag().getList("nodes", Tag.TAG_COMPOUND)) {
            var id = UUID.fromString(((CompoundTag) saved).getString("uid"));
            if (pasted.containsKey(id)) made.put(id, pasted.get(id));
        }
        pasted.forEach(made::putIfAbsent);
        copy.canvases.forEach((place, canvas) -> {
            if (!made.containsKey(place)) return;
            var places = new HashMap<UUID, Vector2f>();
            canvas.forEach((node, at) -> places.put(made.containsKey(node) ? made.get(node).getUid() : node, new Vector2f(at)));
            ((VFXGraphModel) model).getCanvases().put(made.get(place).getUid(), places);
        });
        for (var node : made.values()) {
            if (!(node instanceof ContextNodeModel section) || !(VFXContext.of(section) instanceof GroupContext group)) continue;
            var name = group.name();
            VFXGraph.setOption(section, GroupContext.NAME, "");
            VFXGraph.setOption(section, GroupContext.NAME, freeGroupName(name));
        }
        settleGroups(made.values(), copy.groups, from);
        for (var node : made.values()) {
            var link = Inheritance.linkOf(node);
            if (link.exists()) VFXGraph.setOption((ContextNodeModel) node, InitializeContext.PARENT, link.copied(made));
        }
        for (var entry : copy.triggers) {
            var link = (CompoundTag) entry;
            if (!(model.getModel(link.getUUID("to")) instanceof ContextNodeModel set) || !TriggerBlock.is(made.get(link.getUUID("from")))) continue;
            model.createWire(set.getInputsById().get(VFXContext.FLOW_IN), ((NodeModel) made.get(link.getUUID("from"))).getOutputsById().get(TriggerBlock.EVENT));
        }
        if (!here) return made;
        for (var entry : copy.links) {
            var link = (CompoundTag) entry;
            if (!(model.getModel(link.getUUID("from")) instanceof NodeModel feeding) || !(made.get(link.getUUID("to")) instanceof NodeModel to)) continue;
            var output = feeding.getOutputsById().get(link.getString("output"));
            var input = to.getInputsById().get(link.getString("input"));
            if (output != null && input != null) model.createWire(input, output);
        }
        return made;
    }

    /** Has what was pasted find the module groups it uses: here, where it is from, or in a copy of theirs. */
    private void settleGroups(Collection<AbstractNodeModel> pasted, Map<UUID, Copy> groups, @Nullable IResourcePath from) {
        var open = new ArrayList<BlockNodeModel>();
        for (var node : pasted) {
            if (node instanceof ContextNodeModel section) open.addAll(section.getBlocks());
        }
        var brought = new HashMap<UUID, Group>();
        for (int i = 0; i < open.size(); i++) {
            var block = open.get(i);
            if (!(VFXGraph.nodeOf(block) instanceof GroupBlock use) || use.ref().vfxGraph() != null) continue;
            var ref = use.ref();
            if (from != null) {
                VFXGraph.setOption(block, GroupBlock.GROUP, new GroupRef(from, ref.id(), ref.name(), ref.inputs()));
                continue;
            }
            var group = brought.getOrDefault(ref.id(), VFXGroups.of(block));
            // of the same name, but does it do the same?
            if (group != null && !group.model().getUid().equals(ref.id()) && !group.ref().inputs().equals(ref.inputs())) group = brought.get(ref.id());
            if (group == null && groups.containsKey(ref.id())) {
                for (var node : paste(groups.get(ref.id()), null).values()) {
                    if (!(node instanceof ContextNodeModel section)) continue;
                    group = new Group(null, graph, section);
                    brought.put(ref.id(), group);
                    open.addAll(section.getBlocks());
                }
            }
            if (group != null) GroupEdits.point(block, group);
        }
    }

    /**
     * Switches off all emitters but one and those it needs: what sets it off or is asked by name, of which nothing is
     * drawn, and the smoke it feeds or reads.
     */
    public static void playOnly(VFXGraph graph, UUID initialize) {
        var outline = VFXOutline.of(graph);
        var needed = new LinkedHashSet<Emitter>();
        for (var emitter : outline.emitters()) {
            if (emitter.initialize().getUid().equals(initialize)) needed.add(emitter);
        }
        var smoking = new HashSet<Emitter>();
        var open = new ArrayList<>(needed);
        for (int i = 0; i < open.size(); i++) {
            for (var reference : references(open.get(i))) {
                var other = referred(outline, open.get(i), reference);
                if (other == null) continue;
                if (reference.isToSmoke()) smoking.add(other);
                if (needed.add(other)) open.add(other);
            }
            for (var wire : open.get(i).initialize().getInputsById().get(VFXContext.FLOW_IN).getConnectedWires()) {
                if (!isTrigger(wire)) continue;
                var section = ((BlockNodeModel) wire.getFromPort().getNodeModel()).getContextNodeModel();
                for (var emitter : outline.emitters()) {
                    if (emitter.updates().stream().anyMatch(update -> update == section || VFXGroups.uses(update, section)) && needed.add(emitter)) open.add(emitter);
                }
            }
        }
        for (var emitter : outline.emitters()) {
            if (!needed.contains(emitter)) emitter.initialize().setState(ModelState.DISABLED);
            else if (!emitter.initialize().getUid().equals(initialize)) {
                for (var output : emitter.outputs()) {
                    if (!smoking.contains(emitter) || !isSmoke(output)) output.setState(ModelState.DISABLED);
                }
            }
        }
    }

    private static boolean isSmoke(ContextNodeModel output) {
        return VFXContext.of(output) instanceof SmokeOutputContext && output.getState() != ModelState.DISABLED;
    }

    private static boolean isLiquid(Emitter emitter) {
        return nodes(emitter).stream().anyMatch(LiquidBlock.class::isInstance);
    }

    /** What goes by other systems in an emitter. */
    private static List<SystemReference> references(Emitter emitter) {
        return nodes(emitter).stream().filter(SystemReference.class::isInstance).map(SystemReference.class::cast).toList();
    }

    /** All that is at work in an emitter, in its module groups too. */
    private static List<Object> nodes(Emitter emitter) {
        var nodes = new ArrayList<Object>();
        var seen = new LinkedHashSet<AbstractNodeModel>(emitter.sections());
        var open = new ArrayList<>(seen);
        for (int i = 0; i < open.size(); i++) {
            var node = open.get(i);
            if (node.getState() == ModelState.DISABLED) continue;
            var known = VFXGraph.nodeOf(node);
            if (known != null) nodes.add(known);
            var next = new ArrayList<>(VFXOutline.sources(node));
            if (node instanceof ContextNodeModel section) next.addAll(section.getBlocks());
            var group = node instanceof NodeModel module ? VFXGroups.of(module) : null;
            if (group != null) next.add(group.model());
            for (var other : next) if (seen.add(other)) open.add(other);
        }
        return nodes;
    }

    /** The one the compiler finds for it. */
    @Nullable
    private static Emitter referred(VFXOutline outline, Emitter from, SystemReference reference) {
        var name = reference.system();
        if (reference.isToLiquid()) return among(outline.emitters().stream().filter(VFXEdits::isLiquid).toList(), from, name);
        if (!reference.isToSmoke()) {
            return outline.emitters().stream().filter(emitter -> emitter != from && !name.isEmpty() && emitter.name().equals(name)).findFirst().orElse(null);
        }
        return among(outline.emitters().stream().filter(emitter -> emitter.outputs().stream().anyMatch(VFXEdits::isSmoke)).toList(), from, name);
    }

    @Nullable
    private static Emitter among(List<Emitter> fitting, Emitter from, String name) {
        if (name.isEmpty() && fitting.contains(from)) return from;
        return fitting.stream().filter(emitter -> name.isEmpty() || emitter.name().equals(name)).findFirst().orElse(null);
    }

    public static boolean isTrigger(@Nullable WireModel wire) {
        return wire != null && wire.getFromPort() != null && TriggerBlock.is(wire.getFromPort().getNodeModel());
    }
}
