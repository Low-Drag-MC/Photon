package com.lowdragmc.photon.client.vfx.graph.group;

import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.BlockNode;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.ModelState;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXLibrary;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.Nullable;

/** Finds module groups, and what can be said of them. */
public final class VFXGroups {

    /** @param path the library graph it is in, null for the one at hand */
    public record Group(@Nullable IResourcePath path, VFXGraph graph, ContextNodeModel model) {
        public String name() {
            return VFXContext.of(model) instanceof GroupContext context ? context.name() : "";
        }

        /** By name, in the order its modules use them. */
        public Map<String, NodeModel> inputs() {
            var inputs = new LinkedHashMap<String, NodeModel>();
            for (var node : inputNodes()) {
                var name = ((GroupInputNode) VFXGraph.nodeOf(node)).name();
                if (!name.isEmpty()) inputs.putIfAbsent(name, node);
            }
            return inputs;
        }

        /** With those of a name that another has already. */
        public List<NodeModel> inputNodes() {
            var inputs = new ArrayList<NodeModel>();
            var seen = new HashSet<AbstractNodeModel>();
            for (var block : model.getBlocks()) collectInputs(block, inputs, seen);
            return inputs;
        }

        /** To it as it is now. */
        public GroupRef ref() {
            var inputs = new ArrayList<GroupRef.Input>();
            inputs().forEach((name, node) -> inputs.add(new GroupRef.Input(name, ((GroupInputNode) VFXGraph.nodeOf(node)).type())));
            return new GroupRef(path, model.getUid(), name(), inputs);
        }
    }

    /** One of every kind of context there is, to ask what it takes. */
    private static final class Sections {
        static final List<VFXContext> ALL = new ArrayList<>();

        static {
            for (var type : VFXGraph.NODE_REGISTRY.getNodeClasses()) {
                if (!VFXContext.class.isAssignableFrom(type) || type == GroupContext.class || Modifier.isAbstract(type.getModifiers())) continue;
                try {
                    ALL.add((VFXContext) type.getDeclaredConstructor().newInstance());
                } catch (ReflectiveOperationException e) {
                    Photon.LOGGER.error("Context {} has no public default constructor", type.getName(), e);
                }
            }
        }
    }

    private VFXGroups() {
    }

    private static void collectInputs(AbstractNodeModel node, List<NodeModel> inputs, Set<AbstractNodeModel> seen) {
        if (!seen.add(node)) return;
        if (VFXGraph.nodeOf(node) instanceof GroupInputNode) inputs.add((NodeModel) node);
        for (var source : VFXOutline.sources(node)) collectInputs(source, inputs, seen);
    }

    // ---- finding them ------------------------------------------------------------------------

    /** @param path where {@code graph} is saved, for others to use its groups; null for its own modules */
    public static List<Group> in(@Nullable IResourcePath path, VFXGraph graph) {
        var groups = new ArrayList<Group>();
        for (var node : graph.graphModel.getNodeModels()) {
            if (node instanceof ContextNodeModel model && VFXContext.of(model) instanceof GroupContext) groups.add(new Group(path, graph, model));
        }
        return groups;
    }

    /** Those of a graph of the library. */
    public static List<Group> in(IResourcePath path) {
        var saved = VFXLibrary.get(path);
        return saved == null ? List.of() : in(path, saved.graph());
    }

    /** Those of the whole library, by the graphs they are in. */
    public static Map<IResourcePath, List<Group>> library() {
        var library = new LinkedHashMap<IResourcePath, List<Group>>();
        for (var entry : VFXGraphResource.INSTANCE.getResourceInstance().listAllResourceEntries()) {
            var groups = in(entry.path());
            if (!groups.isEmpty()) library.put(entry.path(), groups);
        }
        return library;
    }

    /** The one {@code module} uses; null when it uses none, or none that is there. */
    @Nullable
    public static Group of(NodeModel module) {
        if (!(VFXGraph.nodeOf(module) instanceof GroupBlock block)) return null;
        var ref = block.ref();
        var saved = ref.vfxGraph() == null ? null : VFXLibrary.get(ref.vfxGraph());
        var graph = ref.vfxGraph() == null ? VFXGraph.of(module) : saved == null ? null : saved.graph();
        if (graph == null) return null;
        Group named = null;
        for (var group : in(ref.vfxGraph(), graph)) {
            if (group.model.getUid().equals(ref.id())) return group;
            // made anew under its old name
            if (named == null && !ref.name().isEmpty() && group.name().equals(ref.name())) named = group;
        }
        return named;
    }

    /** The graphs of the library that {@code graph} has groups from, whether they are there or not. */
    public static Set<IResourcePath> librariesOf(VFXGraph graph) {
        var libraries = new HashSet<IResourcePath>();
        for (var node : graph.graphModel.getNodeModels()) {
            if (!(node instanceof ContextNodeModel section)) continue;
            for (var module : section.getBlocks()) {
                if (VFXGraph.nodeOf(module) instanceof GroupBlock block && block.ref().vfxGraph() != null) libraries.add(block.ref().vfxGraph());
            }
        }
        return libraries;
    }

    /** @param libraries every library graph one of them is in, or should be: null for one that is missing */
    public record Used(Set<ContextNodeModel> groups, Map<IResourcePath, VFXLibrary.Saved> libraries) {
    }

    /** The groups the particle systems of {@code graph} use, directly or one within another. */
    public static Used usedBy(VFXGraph graph) {
        var used = new Used(new HashSet<>(), new HashMap<>());
        for (var node : graph.graphModel.getNodeModels()) {
            if (node instanceof ContextNodeModel section && !(VFXContext.of(section) instanceof GroupContext)) collect(section, used);
        }
        return used;
    }

    private static void collect(ContextNodeModel section, Used used) {
        for (var block : section.getBlocks()) {
            if (!(VFXGraph.nodeOf(block) instanceof GroupBlock use)) continue;
            var path = use.ref().vfxGraph();
            if (path != null) used.libraries.put(path, VFXLibrary.get(path));
            var group = of(block);
            if (group != null && used.groups.add(group.model)) collect(group.model, used);
        }
    }

    /** Whether the modules of {@code section} use {@code group}, directly or in others. */
    public static boolean uses(ContextNodeModel section, ContextNodeModel group) {
        var used = new Used(new HashSet<>(), new HashMap<>());
        collect(section, used);
        return used.groups.contains(group);
    }

    // ---- where they fit ----------------------------------------------------------------------

    /** Whether {@code module} can run in {@code section}, with all that is in it when it is a group. */
    public static boolean takes(VFXContext section, NodeModel module) {
        if (!(section instanceof GroupContext context)) return takes(section, module, new HashSet<>());
        var group = of(module);
        if (group != null) return takes(section, group);
        var own = section.getContextNodeModel();
        return own != null && Sections.ALL.stream().anyMatch(kind -> context.isFor(kind) && takes(kind, module)
                && own.getBlocks().stream().allMatch(other -> other == module || takes(kind, other)));
    }

    /** Whether {@code group} can be used in {@code section}. */
    public static boolean takes(VFXContext section, Group group) {
        if (!section.acceptsBlock(GroupBlock.class)) return false;
        if (!(section instanceof GroupContext context)) return takes(section, group.model, new HashSet<>());
        var own = section.getContextNodeModel();
        if (own == null || group.model == own || uses(group.model, own)) return false;
        return Sections.ALL.stream().anyMatch(kind -> context.isFor(kind) && takes(kind, group)
                && own.getBlocks().stream().allMatch(other -> takes(kind, other)));
    }

    private static boolean takes(VFXContext section, NodeModel module, Set<ContextNodeModel> seen) {
        if (!(VFXGraph.nodeOf(module) instanceof BlockNode block) || !section.acceptsBlock(block.getClass())) return false;
        var group = of(module);
        return group == null || takes(section, group.model, seen);
    }

    private static boolean takes(VFXContext section, ContextNodeModel group, Set<ContextNodeModel> seen) {
        return !seen.add(group) || VFXContext.of(group) instanceof GroupContext context && context.isFor(section) && group.getBlocks().stream().allMatch(inner -> inner.getState() == ModelState.DISABLED || takes(section, inner, seen));
    }

    /** The kinds of sections it can be used in. */
    public static List<VFXContext> sections(ContextNodeModel group) {
        return Sections.ALL.stream().filter(kind -> takes(kind, group, new HashSet<>())).toList();
    }
}
