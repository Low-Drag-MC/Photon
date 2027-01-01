package com.lowdragmc.photon.client.vfx.graph.group;

import com.lowdragmc.kilagraph.graph.exec.EvaluationEnvironment;
import com.lowdragmc.kilagraph.rendertype.nodes.logic.AndNode;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.IVariableNode;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.ModelState;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.BlockNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.variable.VariableDeclarationModelBase;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.variable.VariableScope;
import com.lowdragmc.photon.client.vfx.graph.VFXArrangement;
import com.lowdragmc.photon.client.vfx.graph.VFXEdits;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.block.VFXBlock;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.group.VFXGroups.Group;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2f;

/** Changes to a graph in terms of its module groups. */
public final class GroupEdits {
    private final VFXGraph graph;
    private final VFXEdits edits;

    public GroupEdits(VFXGraph graph) {
        this.graph = graph;
        this.edits = new VFXEdits(graph);
    }

    // ---- what is used and what there is -------------------------------------------------------

    /** Brings the inputs of every block that uses a group in line with the group. Whether any was behind. */
    public boolean sync() {
        boolean changed = false;
        for (var block : blocks()) {
            var group = VFXGroups.of(block);
            if (group != null) changed |= point(block, group);
        }
        return changed;
    }

    /** Whether {@link #sync} would take away or give another name to an input that something is wired to or set at. */
    public boolean movesInputs() {
        for (var block : blocks()) {
            var group = VFXGroups.of(block);
            if (group == null) continue;
            var now = group.ref().inputs();
            for (var input : ((GroupBlock) VFXGraph.nodeOf(block)).ref().inputs()) {
                var port = block.getInputsById().get(input.name());
                if (port != null && (port.isConnected() || isSet(port)) && !now.contains(input)) return true;
            }
        }
        return false;
    }

    private static boolean isSet(PortModel port) {
        var constant = port.getEmbeddedValue();
        return constant != null && !Objects.equals(constant.getValue(), constant.getDefaultValue());
    }

    /** Has {@code block} use {@code group}. What it gives stays, by the names of the inputs; whether anything changed. */
    public static boolean point(NodeModel block, Group group) {
        var before = ((GroupBlock) VFXGraph.nodeOf(block)).ref();
        var now = group.ref();
        if (now.equals(before)) return false;
        int renamed = renamed(before.inputs(), now.inputs());
        Object value = null;
        PortModel source = null;
        if (renamed >= 0) {
            var port = block.getInputsById().get(before.inputs().get(renamed).name());
            value = valueOf(port);
            source = port == null ? null : VFXOutline.sourceOf(port);
            if (port != null) block.getGraphModel().deleteWires(List.copyOf(port.getConnectedWires()));
        }
        VFXGraph.setOption(block, GroupBlock.GROUP, now);
        var known = new HashMap<String, String>();
        for (var input : before.inputs()) known.put(input.name(), input.type());
        var inputs = group.inputs();
        for (int i = 0; i < now.inputs().size(); i++) {
            var input = now.inputs().get(i);
            var port = block.getInputsById().get(input.name());
            if (known.containsKey(input.name()) || port == null) continue;
            var constant = port.getEmbeddedValue();
            var fallback = valueOf(inputs.get(input.name()).getInputsById().get(GroupInputNode.DEFAULT));
            if (constant != null && fallback != null) {
                constant.setDefaultValue(fallback);
                constant.setValue(i == renamed && value != null ? value : fallback);
            }
            if (i == renamed && source != null) block.getGraphModel().createWire(port, source);
        }
        return true;
    }

    /** The one input that has another name now, -1 when it is not that. */
    private static int renamed(List<GroupRef.Input> before, List<GroupRef.Input> now) {
        if (before.size() != now.size()) return -1;
        int at = -1;
        for (int i = 0; i < now.size(); i++) {
            if (before.get(i).equals(now.get(i))) continue;
            if (at >= 0 || !before.get(i).type().equals(now.get(i).type())) return -1;
            at = i;
        }
        return at;
    }

    /** A copy of what is set at {@code port}; null while something is wired to it. */
    @Nullable
    private static Object valueOf(@Nullable PortModel port) {
        var constant = port == null || port.isConnected() ? null : port.getEmbeddedValue();
        return constant == null ? null : constant.copy().getValue();
    }

    public BlockNodeModel use(Group group, ContextNodeModel section, int index) {
        var block = edits.add(section, GroupBlock.class, index);
        point(block, group);
        return block;
    }

    public Group create(String name, Vector2f at) {
        var model = graph.addContext(GroupContext.class, at.x, at.y);
        VFXGraph.setOption(model, GroupContext.NAME, "");
        VFXGraph.setOption(model, GroupContext.NAME, edits.freeGroupName(name));
        return new Group(null, graph, model);
    }

    // ---- into a group and out of it ------------------------------------------------------------

    /**
     * Puts modules of one section into a group of their own, used where the first of them was. What they share with
     * other modules becomes an input: it stays the same for all of them.
     */
    public BlockNodeModel pack(Collection<BlockNodeModel> chosen, String name, Vector2f at) {
        var modules = new ArrayList<>(chosen);
        var section = modules.getFirst().getContextNodeModel();
        boolean grouped = VFXContext.of(section) instanceof GroupContext;
        modules.sort(Comparator.comparingInt(section::indexOf));
        int index = section.indexOf(modules.getFirst());
        record Joint(PortModel from, String name, List<PortModel> to) {
        }
        var joints = new ArrayList<Joint>();
        var outline = VFXOutline.of(graph);
        var users = outline.users();
        var names = new LinkedHashSet<String>();
        for (var port : inputsOf(outline, modules, grouped)) {
            var from = VFXOutline.sourceOf(port);
            if (from == null) continue;
            var asked = grouped && VFXGraph.nodeOf((AbstractNodeModel) from.getNodeModel()) instanceof GroupInputNode input ? input.name() : null;
            var place = outline.placeOf((AbstractNodeModel) from.getNodeModel());
            if (asked == null && (!VFXOutline.computes(place) || modules.containsAll(users.getOrDefault(place, Set.of())))) continue;
            var joint = joints.stream().filter(other -> other.from == from).findFirst().orElse(null);
            if (joint == null) {
                if (!GroupInputNode.isInput(from.getDataTypeHandle())) continue;
                var node = (AbstractNodeModel) from.getNodeModel();
                var wanted = asked != null ? asked : node.getName().isBlank() ? node.getTitle().getString() : node.getName();
                joint = new Joint(from, free(wanted, names), new ArrayList<>());
                joints.add(joint);
            }
            joint.to.add(port);
        }
        var group = create(name, at);
        for (var joint : joints) {
            var input = input(joint.name, GroupInputNode.nameOf(joint.from.getDataTypeHandle()), ((AbstractNodeModel) joint.to.getFirst().getNodeModel()).getPosition());
            for (var port : joint.to) replaceSource(port, input.getOutputsById().get(GroupInputNode.VALUE));
        }
        for (var module : modules) edits.move(module, group.model(), -1);
        var block = use(group, section, index);
        for (var joint : joints) graph.graphModel.createWire(block.getInputsById().get(joint.name), joint.from);
        return block;
    }

    /**
     * Those of the modules and of everything only they use.
     *
     * @param grouped whether they are in a group: what that asks for stays there, and what it is asked with
     */
    private static List<PortModel> inputsOf(VFXOutline outline, Collection<BlockNodeModel> modules, boolean grouped) {
        var ports = new ArrayList<PortModel>();
        var nodes = new LinkedHashSet<AbstractNodeModel>(modules);
        for (var module : modules) nodes.addAll(outline.nodesOf(module));
        outline.users().forEach((place, by) -> {
            if (by.isEmpty() || !modules.containsAll(by)) return;
            nodes.add(place);
            nodes.addAll(outline.nodesOf(place));
        });
        if (grouped) {
            var own = new LinkedHashSet<AbstractNodeModel>(modules);
            modules.forEach(module -> collectOwn(module, own));
            nodes.retainAll(own);
        }
        for (var node : nodes) {
            if (node instanceof NodeModel model) ports.addAll(model.getInputsByDisplayOrder());
        }
        return ports;
    }

    private static void collectOwn(AbstractNodeModel node, Set<AbstractNodeModel> nodes) {
        for (var source : VFXOutline.sources(node)) {
            if (!(VFXGraph.nodeOf(source) instanceof GroupInputNode) && nodes.add(source)) collectOwn(source, nodes);
        }
    }

    private static String free(String wanted, Set<String> taken) {
        var name = wanted.isBlank() ? GroupInputNode.VALUE : wanted.strip();
        for (int i = 2; !taken.add(name); i++) name = wanted.strip() + " " + i;
        return name;
    }

    private NodeModel input(String name, String type, Vector2f at) {
        var node = graph.addNode(GroupInputNode.class, at.x, at.y);
        VFXGraph.setOption(node, GroupInputNode.TYPE, type);
        VFXGraph.setOption(node, GroupInputNode.NAME, name);
        return node;
    }

    private void replaceSource(PortModel input, PortModel source) {
        graph.graphModel.deleteWires(List.copyOf(input.getConnectedWires()));
        graph.graphModel.createWire(input, source);
    }

    /** Has whoever uses the group give the value of {@code port}; what it is so far is what they start from. */
    public NodeModel ask(PortModel port, Group group, Vector2f at) {
        var value = valueOf(port);
        var source = VFXOutline.sourceOf(port);
        var node = input(free(port.getDisplayName().getString(), new LinkedHashSet<>(group.inputs().keySet())), GroupInputNode.nameOf(port.getDataTypeHandle()), at);
        if (source == null) setDefault(node, value);
        else graph.graphModel.createWire(node.getInputsById().get(GroupInputNode.DEFAULT), source);
        edits.feed(port, node.getOutputsById().get(GroupInputNode.VALUE));
        return node;
    }

    /** False when it cannot be written down, as a texture. */
    private static boolean setDefault(NodeModel input, @Nullable Object value) {
        var constant = input.getInputsById().get(GroupInputNode.DEFAULT).getEmbeddedValue();
        if (constant == null || value == null) return false;
        return constant.trySetValue(value instanceof Integer argb && constant.getValue() instanceof HDRColor ? HDRColor.fromARGB(argb) : value);
    }

    /** Puts the modules of the group in the place of {@code block}, with what it gives them. The group stays as it is. */
    public List<BlockNodeModel> unpack(BlockNodeModel block) {
        var group = VFXGroups.of(block);
        if (group == null) return List.of();
        var section = block.getContextNodeModel();
        var copy = new VFXEdits(group.graph()).copyModules(group.model().getBlocks()).alone();
        var modules = edits.pasteModules(copy, section, section.indexOf(block) + 1, group.path());
        var condition = VFXBlock.dependsOn(block);
        var source = condition == null ? null : VFXOutline.sourceOf(condition);
        boolean on = block.getState() != ModelState.DISABLED && group.model().getState() != ModelState.DISABLED
                && (source != null || condition == null || VFXBlock.isUnset(condition));
        var nodes = new LinkedHashSet<AbstractNodeModel>();
        for (var module : modules) {
            if (!on) module.setState(ModelState.DISABLED);
            collect(module, nodes);
        }
        for (var node : nodes) {
            if (!(VFXGraph.nodeOf(node) instanceof GroupInputNode input)) continue;
            var given = block.getInputsById().get(input.name());
            if (given != null) fill((NodeModel) node, given);
        }
        if (source != null) modules.forEach(module -> depend(module, source));
        edits.remove(List.of(block));
        return modules;
    }

    /** Has {@code module} depend on {@code condition}, besides what it depends on already. */
    private void depend(NodeModel module, PortModel condition) {
        var port = VFXBlock.dependsOn(module);
        if (port == null) return;
        var own = VFXOutline.sourceOf(port);
        if (own == null) {
            if (VFXBlock.isUnset(port)) replaceSource(port, condition);
            return;
        }
        var at = ((AbstractNodeModel) own.getNodeModel()).getPosition();
        var both = graph.addNode(AndNode.class, at.x, at.y + VFXArrangement.NODE_GAP);
        graph.connect((NodeModel) own.getNodeModel(), own.getUniqueName(), both, "a");
        graph.connect((NodeModel) condition.getNodeModel(), condition.getUniqueName(), both, "b");
        replaceSource(port, both.getOutputsById().get("out"));
    }

    private static void collect(AbstractNodeModel node, Set<AbstractNodeModel> nodes) {
        for (var source : VFXOutline.sources(node)) {
            if (nodes.add(source)) collect(source, nodes);
        }
    }

    /** Has everything that takes the value of {@code input} take what {@code given} is given. */
    private void fill(NodeModel input, PortModel given) {
        var source = VFXOutline.sourceOf(given);
        var value = valueOf(given);
        for (var port : List.copyOf(input.getOutputsById().get(GroupInputNode.VALUE).getConnectedPorts())) {
            if (source != null) {
                replaceSource(port, source);
            } else if (port.getDataTypeHandle().equals(given.getDataTypeHandle()) && port.getEmbeddedValue() != null) {
                graph.graphModel.deleteWires(List.copyOf(port.getConnectedWires()));
                port.getEmbeddedValue().setValue(value);
            } else {
                // of another kind: the value goes through what turns the one into the other
                graph.graphModel.deleteWires(List.copyOf(input.getInputsById().get(GroupInputNode.DEFAULT).getConnectedWires()));
                setDefault(input, value);
            }
        }
        if (!input.getOutputsById().get(GroupInputNode.VALUE).isConnected()) graph.graphModel.deleteNode(input, true, true);
    }

    // ---- between a graph and the library -------------------------------------------------------

    /** A graph with nothing but {@code group} and what it uses, for the library. */
    public static VFXGraph alone(Group group) {
        var library = new VFXGraph(false);
        library.graphModel.setReferenceResolver(group.graph().graphModel.getReferenceResolver());
        new VFXEdits(library).pasteSections(new VFXEdits(group.graph()).copySections(List.of(group.model())), null, new Vector2f());
        var edits = new GroupEdits(library);
        // what the user of an effect sets there is asked of whoever uses the group
        for (var node : List.copyOf(library.graphModel.getNodeModels())) {
            if (!(node instanceof IVariableNode variable) || !(variable.getVariable() instanceof VariableDeclarationModelBase declared)
                    || declared.getScope() != VariableScope.EXPOSED || !GroupInputNode.isInput(declared.getDataTypeHandle())) continue;
            var output = ((NodeModel) node).getOutputsById().values().stream().findFirst().orElse(null);
            if (output == null) continue;
            var input = edits.input(declared.getName(), GroupInputNode.nameOf(declared.getDataTypeHandle()), node.getPosition());
            for (var port : List.copyOf(output.getConnectedPorts())) edits.replaceSource(port, input.getOutputsById().get(GroupInputNode.VALUE));
            if (setDefault(input, EvaluationEnvironment.defaultValueOf(declared))) library.graphModel.deleteNode(node, true, true);
            else library.graphModel.createWire(input.getInputsById().get(GroupInputNode.DEFAULT), output);
        }
        edits.passOn();
        for (var variable : List.copyOf(library.graphModel.getGraphVariableModels())) {
            if (library.graphModel.getNodeModels().stream().noneMatch(node -> node instanceof IVariableNode used && used.getVariable() == variable)) {
                library.graphModel.deleteVariableDeclaration(variable, true);
            }
        }
        return library;
    }

    /** Has what a group within another asks for asked by that one as well. */
    private void passOn() {
        for (boolean more = true; more; ) {
            more = false;
            for (var block : blocks()) {
                var group = VFXGroups.of(block);
                if (group == null) continue;
                more |= feedNew(block, group, asked -> {
                    var input = input(asked.name(), asked.type(), new Vector2f());
                    setDefault(input, valueOf(block.getInputsById().get(asked.name())));
                    return input.getOutputsById().get(GroupInputNode.VALUE);
                });
            }
        }
    }

    /** Points {@code block} to {@code group} and gives it something for the inputs it did not have. Whether there were any. */
    private boolean feedNew(BlockNodeModel block, Group group, Function<GroupRef.Input, PortModel> source) {
        var before = ((GroupBlock) VFXGraph.nodeOf(block)).ref().inputs().stream().map(GroupRef.Input::name).toList();
        point(block, group);
        boolean any = false;
        for (var input : ((GroupBlock) VFXGraph.nodeOf(block)).ref().inputs()) {
            var from = before.contains(input.name()) ? null : source.apply(input);
            if (from == null) continue;
            graph.graphModel.createWire(block.getInputsById().get(input.name()), from);
            any = true;
        }
        return any;
    }

    private List<BlockNodeModel> blocks() {
        var blocks = new ArrayList<BlockNodeModel>();
        for (var node : graph.graphModel.getNodeModels()) {
            if (node instanceof ContextNodeModel section) blocks.addAll(section.getBlocks());
        }
        return blocks;
    }

    /** Uses the one {@link #alone} made of {@code group}, saved at {@code path}, in its place. */
    public void replace(Group group, IResourcePath path) {
        var saved = VFXGroups.in(path).stream().filter(other -> other.name().equals(group.name())).findFirst().orElse(null);
        if (saved == null) return;
        for (var block : blocks()) {
            var used = VFXGroups.of(block);
            if (used == null || used.model() != group.model()) continue;
            feedNew(block, saved, input -> {
                var variable = graph.graphModel.getGraphVariableModels().stream().filter(declared -> declared != null
                        && declared.getScope() == VariableScope.EXPOSED && declared.getName().equals(input.name())).findFirst().orElse(null);
                return variable == null ? null : graph.graphModel.createVariableNode(variable, new Vector2f(), null, null).getOutputPort();
            });
        }
        edits.remove(List.of(group.model()));
    }

    /** Has {@code block} use a copy in this graph rather than the group of the library. */
    @Nullable
    public Group bring(BlockNodeModel block, Vector2f at) {
        var group = VFXGroups.of(block);
        if (group == null || group.path() == null) return null;
        var copy = new VFXEdits(group.graph()).copySections(List.of(group.model()));
        for (var pasted : edits.pasteSections(copy, null, at, group.path())) {
            if (!(VFXContext.of(pasted) instanceof GroupContext)) continue;
            var own = new Group(null, graph, pasted);
            point(block, own);
            return own;
        }
        return null;
    }
}
