package com.lowdragmc.photon.client.vfx.graph.inherit;

import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.photon.client.vfx.graph.VFXEdits;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXLibrary;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline.Emitter;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.inherit.EmitterLink.Part;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2f;

/**
 * Emitters that follow one of the library. Such an emitter is a whole one, which plays without the other; it only takes
 * over what changes there, except where it was changed itself.
 */
public final class Inheritance {
    /** An emitter to follow. */
    public record Parent(IResourcePath path, ContextNodeModel initialize) {
        public String name() {
            return VFXContext.of(initialize) instanceof InitializeContext context ? context.name() : "";
        }
    }

    /**
     * What an emitter has of its own.
     *
     * @param changed the settings of a part that differ, by what {@link #option} and {@link #input} call them
     * @param added   sections and modules the parent does not have
     * @param removed what of the parent it does without
     */
    public record Differences(Map<AbstractNodeModel, Set<String>> changed, Set<AbstractNodeModel> added, List<Part> removed) {
        public static final Differences NONE = new Differences(Map.of(), Set.of(), List.of());

        public int count() {
            return changed.values().stream().mapToInt(Set::size).sum() + added.size() + removed.size();
        }

        public boolean isChanged(AbstractNodeModel part, String setting) {
            return changed.getOrDefault(part, Set.of()).contains(setting);
        }
    }

    private static final BiPredicate<UUID, String> NOTHING = (id, what) -> false;

    private final VFXGraph graph;

    public Inheritance(VFXGraph graph) {
        this.graph = graph;
    }

    public static String option(String id) {
        return Fingerprints.OPTION + id;
    }

    public static String input(String name) {
        return Fingerprints.INPUT + name;
    }

    // ---- what is followed --------------------------------------------------------------------

    public static EmitterLink linkOf(AbstractNodeModel initialize) {
        return VFXContext.of(initialize) instanceof InitializeContext context ? context.link() : EmitterLink.NONE;
    }

    /** Null when it follows none, or one that is missing. */
    @Nullable
    public static Parent parentOf(EmitterLink link) {
        Parent named = null;
        for (var parent : link.exists() ? parentsIn(link.vfxGraph()) : List.<Parent>of()) {
            if (parent.initialize.getUid().equals(link.id())) return parent;
            // made anew under its old name
            if (named == null && !link.name().isEmpty() && parent.name().equals(link.name())) named = parent;
        }
        return named;
    }

    public static List<Parent> parentsIn(IResourcePath path) {
        var saved = VFXLibrary.get(path);
        if (saved == null) return List.of();
        return VFXOutline.of(saved.graph()).emitters().stream().map(emitter -> new Parent(path, emitter.initialize())).toList();
    }

    /** All there are for a graph saved at {@code here}: none that follows one of its own. */
    public static Map<IResourcePath, List<Parent>> library(@Nullable IResourcePath here) {
        var library = new LinkedHashMap<IResourcePath, List<Parent>>();
        for (var entry : VFXGraphResource.INSTANCE.getResourceInstance().listAllResourceEntries()) {
            var parents = here != null && follows(entry.path(), here, new HashSet<>()) ? List.<Parent>of() : parentsIn(entry.path());
            if (!parents.isEmpty()) library.put(entry.path(), parents);
        }
        return library;
    }

    private static boolean follows(IResourcePath path, IResourcePath other, Set<IResourcePath> seen) {
        if (path.equals(other)) return true;
        var saved = seen.add(path) ? VFXLibrary.get(path) : null;
        return saved != null && followedBy(saved.graph()).stream().anyMatch(parent -> follows(parent, other, seen));
    }

    /** The graphs whose emitters those of {@code graph} follow. */
    public static Set<IResourcePath> followedBy(VFXGraph graph) {
        var followed = new LinkedHashSet<IResourcePath>();
        for (var node : graph.graphModel.getNodeModels()) {
            var link = linkOf(node);
            if (link.exists()) followed.add(link.vfxGraph());
        }
        return followed;
    }

    // ---- following it ------------------------------------------------------------------------

    /** Brings every emitter in line with the one it follows. Whether any was behind. */
    public boolean sync() {
        boolean changed = false;
        for (var emitter : VFXOutline.of(graph).emitters()) changed |= merge(emitter.initialize(), NOTHING, false, false);
        return changed;
    }

    private boolean merge(ContextNodeModel initialize, BiPredicate<UUID, String> reverted, boolean everything, boolean asked) {
        var parent = parentOf(linkOf(initialize));
        return parent != null && new Merge(graph, initialize, parent, reverted, everything).run(asked);
    }

    public ContextNodeModel inherit(Parent parent, Vector2f at) {
        var initialize = graph.addContext(InitializeContext.class, at.x, at.y);
        VFXGraph.setOption(initialize, InitializeContext.NAME, new VFXEdits(graph).freeName(parent.name()));
        follow(initialize, parent, List.of());
        return initialize;
    }

    /** Has an emitter that follows one follow another. What it has of its own stays. */
    public void follow(ContextNodeModel initialize, Parent parent) {
        follow(initialize, parent, linkOf(initialize).parts());
    }

    /** Has an emitter follow a copy of itself in the library. */
    public void followCopy(Emitter emitter, Parent copy) {
        follow(emitter.initialize(), copy, Merge.parts(emitter, new Fingerprints(null), part -> part));
    }

    private void follow(ContextNodeModel initialize, Parent parent, List<Part> parts) {
        // under an id nothing has, so that its parts are found by what they are
        VFXGraph.setOption(initialize, InitializeContext.PARENT, new EmitterLink(parent.path, UUID.randomUUID(), parent.name(), parts));
        new Merge(graph, initialize, parent, NOTHING, false).run(true);
    }

    /** It stays as it is, and is its own from now on. */
    public void release(ContextNodeModel initialize) {
        VFXGraph.setOption(initialize, InitializeContext.PARENT, EmitterLink.NONE);
    }

    // ---- what is its own ---------------------------------------------------------------------

    public Differences differences(Emitter emitter) {
        var link = linkOf(emitter.initialize());
        if (!link.exists()) return Differences.NONE;
        var here = new HashMap<UUID, NodeModel>();
        var parts = Merge.partsOf(emitter);
        parts.forEach(part -> here.put(part.getUid(), part));
        var changed = new HashMap<AbstractNodeModel, Set<String>>();
        var added = new LinkedHashSet<AbstractNodeModel>(parts);
        var removed = new ArrayList<Part>();
        var fingerprints = new Fingerprints(null);
        var order = new HashMap<UUID, List<NodeModel>>();
        for (var part : link.parts()) {
            var model = part.own().map(here::get).orElse(null);
            if (model == null) {
                if (part.section().isEmpty() || removed.stream().noneMatch(other -> Optional.of(other.id()).equals(part.section()))) removed.add(part);
                continue;
            }
            added.remove(model);
            part.section().ifPresent(section -> order.computeIfAbsent(section, key -> new ArrayList<>()).add(model));
            var now = fingerprints.of(model);
            var own = new LinkedHashSet<String>();
            Merge.renamed(part.values(), now).forEach((what, value) -> {
                if (now.containsKey(what) && !now.get(what).equals(value)) own.add(what);
            });
            if (!own.isEmpty()) changed.put(model, own);
        }
        boolean inOrder = Merge.areInOrder(link.parts().stream().map(part -> part.own().map(here::get).orElse(null)), emitter);
        for (var part : link.parts()) {
            if (part.section().isPresent() || !(part.own().map(here::get).orElse(null) instanceof ContextNodeModel section)) continue;
            var now = section.getBlocks().stream().filter(module -> !added.contains(module)).toList();
            boolean moved = !now.equals(order.getOrDefault(part.id(), List.of()));
            if (moved || section == emitter.initialize() && !inOrder) changed.computeIfAbsent(section, key -> new LinkedHashSet<>()).add(Merge.ORDER);
        }
        return new Differences(changed, added, removed);
    }

    /** @param setting null for all of them */
    public void revert(Emitter emitter, NodeModel part, @Nullable String setting) {
        for (var known : linkOf(emitter.initialize()).parts()) {
            if (known.own().filter(part.getUid()::equals).isEmpty()) continue;
            merge(emitter.initialize(), (id, what) -> id.equals(known.id()) && (setting == null || setting.equals(what)), false, true);
        }
    }

    public void revertAll(Emitter emitter) {
        merge(emitter.initialize(), NOTHING, true, true);
    }

    /** Brings back a part of the parent the emitter does without. */
    public void restore(Emitter emitter, Part part) {
        merge(emitter.initialize(), (id, what) -> what == null && id.equals(part.id()), false, true);
    }
}
