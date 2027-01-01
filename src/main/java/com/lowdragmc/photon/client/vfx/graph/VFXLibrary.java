package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.graph.Graph;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.GraphResource;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.IGraphReferenceResolver;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.vfx.graph.group.GroupEdits;
import com.lowdragmc.photon.client.vfx.graph.group.VFXGroups;
import com.lowdragmc.photon.client.vfx.graph.inherit.Inheritance;
import com.lowdragmc.photon.gui.editor.resource.VFXFunctionGraphResource;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import net.minecraft.Util;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

/** The graphs of the library as they were saved last. Whoever asks for one gets the same: it is not to be changed. */
public final class VFXLibrary {

    /**
     * @param source    what it was read from; the library hands out another tag once it is saved again
     * @param functions the functions in it the same way, null for one that is missing
     * @param followed  the graphs with emitters that some of it follow or with groups it uses, null for one that is missing
     * @param problem   why it does not load; the graph is empty then
     */
    public record Saved(CompoundTag source, Map<IResourcePath, CompoundTag> functions, Map<IResourcePath, Saved> followed, VFXGraph graph, @Nullable String problem) {
        private boolean isCurrent(CompoundTag tag) {
            if (source != tag) return false;
            for (var function : functions.entrySet()) {
                if (Functions.saved(function.getKey()) != function.getValue()) return false;
            }
            return areCurrent(followed);
        }
    }

    private static final VFXLibrary SHARED = new VFXLibrary();
    private static final ThreadLocal<VFXLibrary> OWN = new ThreadLocal<>();
    private static final Set<IResourcePath> READ_AHEAD = new HashSet<>();
    @Nullable
    private static CompletableFuture<Map<IResourcePath, Saved>> readingAhead;

    private final Map<IResourcePath, Saved> cache = new HashMap<>();
    /** Being read: emitters that follow each other in a circle stop here. */
    private final Set<IResourcePath> open = new HashSet<>();

    private VFXLibrary() {
    }

    /** Null when there is none. */
    @Nullable
    public static Saved get(IResourcePath path) {
        var own = OWN.get();
        return (own == null ? SHARED : own).find(path);
    }

    /** Whether the graphs are as they were saved last, and those that are null still missing. */
    public static boolean areCurrent(Map<IResourcePath, Saved> graphs) {
        for (var entry : graphs.entrySet()) {
            var tag = tag(entry.getKey());
            var saved = entry.getValue();
            if (saved == null ? tag != null : tag == null || !saved.isCurrent(tag)) return false;
        }
        return true;
    }

    /**
     * Runs {@code task} on a thread beside the game: it reads what it gets from here itself, as a graph is for one
     * thread only. {@link #adopt} hands that over.
     */
    public static <T> T apart(Function<Map<IResourcePath, Saved>, T> task) {
        var own = new VFXLibrary();
        OWN.set(own);
        try {
            return task.apply(own.cache);
        } finally {
            OWN.remove();
        }
    }

    /**
     * A graph to be changed, for whoever gets it.
     *
     * @param source what it was read from
     * @param others those it has something of, to be {@link #adopt}ed
     */
    public record Editable(CompoundTag source, VFXGraph graph, Map<IResourcePath, Saved> others) {
    }

    /** Reads {@code source} on any thread. Null when there is none. */
    @Nullable
    public static Editable edit(@Nullable CompoundTag source, IGraphReferenceResolver resolver) {
        return source == null ? null : apart(others -> {
            var graph = VFXGraphResource.INSTANCE.deserializeGraphResource(source, resolver);
            new Inheritance(graph).sync();
            new GroupEdits(graph).sync();
            return new Editable(source, graph, others);
        });
    }

    public static void adopt(Map<IResourcePath, Saved> read) {
        read.forEach((path, saved) -> {
            var known = SHARED.cache.get(path);
            if (known == null || !areCurrent(Map.of(path, known))) SHARED.cache.put(path, saved);
        });
    }

    @Nullable
    private Saved find(IResourcePath path) {
        if (open.contains(path)) return null;
        var tag = tag(path);
        if (tag == null) {
            cache.remove(path);
            return null;
        }
        var saved = cache.get(path);
        if (saved != null && saved.isCurrent(tag)) return saved;
        var functions = new Functions();
        var followed = new HashMap<IResourcePath, Saved>();
        open.add(path);
        try {
            var graph = VFXGraphResource.INSTANCE.deserializeGraphResource(tag, functions);
            for (var parent : Inheritance.followedBy(graph)) {
                if (!open.contains(parent)) followed.put(parent, find(parent));
            }
            if (!followed.isEmpty()) new Inheritance(graph).sync();
            for (var library : VFXGroups.librariesOf(graph)) {
                if (!open.contains(library)) followed.put(library, find(library));
            }
            new GroupEdits(graph).sync();
            saved = new Saved(tag, functions.used, followed, graph, null);
        } catch (RuntimeException e) {
            Photon.LOGGER.error("VFX graph {} does not load", path, e);
            saved = new Saved(tag, functions.used, followed, new VFXGraph(false), String.valueOf(e.getMessage()));
        } finally {
            open.remove(path);
        }
        cache.keySet().removeIf(cached -> tag(cached) == null);
        cache.put(path, saved);
        return saved;
    }

    /**
     * Goes on reading the graphs beside the game, one after the other, so that whoever wants to list what is in all of
     * them does not have to wait. To be called every now and then.
     */
    public static void readAhead() {
        if (readingAhead != null) {
            if (!readingAhead.isDone()) return;
            adopt(readingAhead.join());
            readingAhead = null;
        }
        for (var entry : VFXGraphResource.INSTANCE.getResourceInstance().listAllResourceEntries()) {
            var path = entry.path();
            if (!READ_AHEAD.add(path) || SHARED.cache.containsKey(path)) continue;
            readingAhead = CompletableFuture.supplyAsync(() -> apart(graphs -> {
                get(path);
                return graphs;
            }), Util.backgroundExecutor()).exceptionally(e -> {
                Photon.LOGGER.error("VFX graph {} does not load", path, e);
                return Map.of();
            });
            return;
        }
    }

    /** As it was saved. */
    @Nullable
    public static CompoundTag tag(IResourcePath path) {
        return VFXGraphResource.INSTANCE.getResourceInstance().getResource(path);
    }

    public static void clear() {
        SHARED.cache.clear();
        READ_AHEAD.clear();
        readingAhead = null;
    }

    /** Finds the functions a graph uses outside of the editor, and remembers which. */
    private static final class Functions implements IGraphReferenceResolver {
        private final Map<IResourcePath, CompoundTag> used = new HashMap<>();
        /** Being read: one that uses itself is not there within itself. */
        private final Set<IResourcePath> open = new HashSet<>();

        @Nullable
        private static CompoundTag saved(IResourcePath path) {
            var kind = VFXFunctionGraphResource.ownerOf(path);
            return kind == null ? null : kind.getResourceInstance().getResource(path);
        }

        @Override
        @Nullable
        public Graph resolve(IResourcePath path) {
            if (path == null || open.contains(path)) return null;
            var kind = VFXFunctionGraphResource.ownerOf(path);
            var tag = saved(path);
            used.put(path, tag);
            if (tag == null) return null;
            open.add(path);
            try {
                return kind.deserializeGraphResource(tag, this);
            } finally {
                open.remove(path);
            }
        }

        @Override
        public void save(IResourcePath path, CompoundTag tag) {
        }

        @Override
        public GraphResource<?> getSourceResource() {
            return VFXGraphResource.INSTANCE;
        }
    }
}
