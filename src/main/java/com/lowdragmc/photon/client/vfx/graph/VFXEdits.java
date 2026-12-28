package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.lowdraglib2.Platform;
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
import com.lowdragmc.photon.client.vfx.graph.VFXOutline.Emitter;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SimulationStageContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import java.util.ArrayList;
import java.util.Collection;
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

    /** Gives {@code emitter} another section, where one of its kind belongs. */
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

    /** Joins them in this order. The outputs draw what is there after the last update. */
    private void chain(ContextNodeModel initialize, List<ContextNodeModel> updates, List<ContextNodeModel> outputs) {
        for (var section : updates) release(section);
        for (var section : outputs) release(section);
        var last = initialize;
        for (var section : updates) {
            graph.flow(last, section);
            last = section;
        }
        for (var section : outputs) graph.flow(last, section);
    }

    private void release(ContextNodeModel section) {
        model.deleteWires(List.copyOf(section.getInputsById().get(VFXContext.FLOW_IN).getConnectedWires()));
    }

    public void remove(Emitter emitter, ContextNodeModel section) {
        if (section == emitter.initialize()) {
            remove(emitter);
            return;
        }
        pruning(() -> {
            var updates = new ArrayList<>(emitter.updates());
            var outputs = new ArrayList<>(emitter.outputs());
            boolean follows = updates.remove(section);
            if (follows) chain(emitter.initialize(), updates, outputs);
            model.deleteNode(section, true, true);
        });
    }

    /** Moves a simulation stage up or down among the others. */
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

    private static boolean isStage(ContextNodeModel section) {
        return VFXContext.of(section) instanceof SimulationStageContext;
    }

    /** Joins a context that belongs to nothing to {@code emitter}. */
    public void attach(Emitter emitter, ContextNodeModel loose) {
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
        pruning(() -> model.deleteNodes(emitter.sections(), true, true));
    }

    /** A name for an emitter that no other one has. */
    public String freeName(String wanted) {
        var taken = new HashSet<String>();
        for (var node : model.getNodeModels()) {
            if (VFXContext.of(node) instanceof InitializeContext context) taken.add(context.name());
        }
        var base = wanted.isBlank() ? "emitter" : wanted.replaceAll("\\s*\\d+$", "");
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

    /** Whether modules of this kind can be in {@code section}. */
    public static boolean fits(BlockNodeModel module, ContextNodeModel section) {
        return module instanceof ICustomNodeModel custom && custom.getNode() instanceof BlockNode node
                && section.getSupportBlockClasses().contains(node.getClass());
    }

    /**
     * Puts a module before the one that is at {@code index} now, in its own section or another one that takes it. In
     * another one it is a new model under the same id.
     */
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

    /** Removes emitters (by their Initialize), sections, modules, shared computations and whatever else there is. */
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

    // ---- what feeds them ---------------------------------------------------------------------

    /** Takes away what is wired to {@code input}: its own value counts again. */
    public void release(PortModel input) {
        pruning(() -> model.deleteWires(List.copyOf(input.getConnectedWires())));
    }

    /** Feeds {@code input} from {@code output} instead of whatever feeds it now. */
    public void feed(PortModel input, PortModel output) {
        pruning(() -> {
            model.deleteWires(List.copyOf(input.getConnectedWires()));
            model.createWire(input, output);
        });
    }

    /** Runs {@code change}, then deletes the nodes nothing uses any more because of it. */
    private void pruning(Runnable change) {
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

    /**
     * Emitters or modules that were copied.
     *
     * @param own   them with what only they use
     * @param whole them with everything they use, for a graph that does not have the rest
     * @param links the wires between the two
     */
    public record Copy(boolean emitters, CompoundTag own, CompoundTag whole, ListTag links) {
    }

    public Copy copy(Collection<Emitter> emitters) {
        var sections = new ArrayList<ContextNodeModel>();
        for (var emitter : emitters) sections.addAll(emitter.sections());
        return copy(sections, null);
    }

    public Copy copyModules(Collection<? extends BlockNodeModel> modules) {
        var outline = VFXOutline.of(graph);
        var sections = new ArrayList<ContextNodeModel>();
        for (var emitter : outline.emitters()) sections.addAll(emitter.sections());
        sections.addAll(outline.loose());
        sections.removeIf(section -> section.getBlocks().stream().noneMatch(modules::contains));
        return copy(sections, Set.copyOf(modules));
    }

    private Copy copy(List<ContextNodeModel> sections, @Nullable Set<BlockNodeModel> only) {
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
        return new Copy(only == null, tag(sections, own, only), tag(sections, all, only), links);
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

    /** Leaves only the blocks with these ids in a saved context, wherever they are in it. */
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
        for (var node : paste(copy).values()) {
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

    /** Puts copied modules into {@code section}; those that cannot be there are left out. */
    public List<BlockNodeModel> pasteModules(Copy copy, ContextNodeModel section, int index) {
        var pasted = new ArrayList<BlockNodeModel>();
        var carriers = new ArrayList<ContextNodeModel>();
        for (var node : paste(copy).values()) {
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

    /** The nodes made, in the order they were copied in, by what they are copies of. */
    private Map<UUID, AbstractNodeModel> paste(Copy copy) {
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
        if (!here) return made;
        for (var entry : copy.links) {
            var link = (CompoundTag) entry;
            if (!(model.getModel(link.getUUID("from")) instanceof NodeModel from) || !(made.get(link.getUUID("to")) instanceof NodeModel to)) continue;
            var output = from.getOutputsById().get(link.getString("output"));
            var input = to.getInputsById().get(link.getString("input"));
            if (output != null && input != null) model.createWire(input, output);
        }
        return made;
    }

    /** Switches off all emitters but one and those it needs to be set off, of which nothing is drawn. */
    public static void playOnly(VFXGraph graph, UUID initialize) {
        var outline = VFXOutline.of(graph);
        var needed = new LinkedHashSet<Emitter>();
        for (var emitter : outline.emitters()) {
            if (emitter.initialize().getUid().equals(initialize)) needed.add(emitter);
        }
        var open = new ArrayList<>(needed);
        for (int i = 0; i < open.size(); i++) {
            for (var wire : open.get(i).initialize().getInputsById().get(VFXContext.FLOW_IN).getConnectedWires()) {
                if (!isTrigger(wire)) continue;
                var section = ((BlockNodeModel) wire.getFromPort().getNodeModel()).getContextNodeModel();
                for (var emitter : outline.emitters()) {
                    if (emitter.updates().contains(section) && needed.add(emitter)) open.add(emitter);
                }
            }
        }
        for (var emitter : outline.emitters()) {
            if (!needed.contains(emitter)) emitter.initialize().setState(ModelState.DISABLED);
            else if (!emitter.initialize().getUid().equals(initialize)) emitter.outputs().forEach(output -> output.setState(ModelState.DISABLED));
        }
    }

    /** The wire from a trigger to what it sets off. */
    public static boolean isTrigger(@Nullable WireModel wire) {
        return wire != null && wire.getFromPort() != null && TriggerBlock.is(wire.getFromPort().getNodeModel());
    }
}
