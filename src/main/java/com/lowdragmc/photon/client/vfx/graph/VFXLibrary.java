package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.graph.Graph;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.GraphResource;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.IGraphReferenceResolver;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.vfx.graph.inherit.Inheritance;
import com.lowdragmc.photon.gui.editor.resource.PhotonShaderFunctionGraphResource;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

/** The graphs of the library as they were saved last. Whoever asks for one gets the same: it is not to be changed. */
public final class VFXLibrary {

    /**
     * @param source    what it was read from; the library hands out another tag once it is saved again
     * @param functions the shader functions in it the same way, null for one that is missing
     * @param followed  the graphs with emitters that some of it follow, null for one that is missing
     * @param problem   why it does not load; the graph is empty then
     */
    public record Saved(CompoundTag source, Map<IResourcePath, CompoundTag> functions, Map<IResourcePath, Saved> followed, VFXGraph graph, @Nullable String problem) {
        private boolean isCurrent(CompoundTag tag) {
            if (source != tag) return false;
            for (var function : functions.entrySet()) {
                if (Functions.saved(function.getKey()) != function.getValue()) return false;
            }
            for (var parent : followed.entrySet()) {
                if (get(parent.getKey()) != parent.getValue()) return false;
            }
            return true;
        }
    }

    private static final Map<IResourcePath, Saved> CACHE = new HashMap<>();
    /** Being read: emitters that follow each other in a circle stop here. */
    private static final Set<IResourcePath> OPEN = new HashSet<>();
    private static final Set<IResourcePath> READ_AHEAD = new HashSet<>();

    private VFXLibrary() {
    }

    /** Null when there is none. */
    @Nullable
    public static Saved get(IResourcePath path) {
        if (OPEN.contains(path)) return null;
        var tag = tag(path);
        if (tag == null) {
            CACHE.remove(path);
            return null;
        }
        var saved = CACHE.get(path);
        if (saved != null && saved.isCurrent(tag)) return saved;
        var functions = new Functions();
        var followed = new HashMap<IResourcePath, Saved>();
        OPEN.add(path);
        try {
            var graph = VFXGraphResource.INSTANCE.deserializeGraphResource(tag, functions);
            for (var parent : Inheritance.followedBy(graph)) {
                if (!OPEN.contains(parent)) followed.put(parent, get(parent));
            }
            if (!followed.isEmpty()) new Inheritance(graph).sync();
            saved = new Saved(tag, functions.used, followed, graph, null);
        } catch (RuntimeException e) {
            Photon.LOGGER.error("VFX graph {} does not load", path, e);
            saved = new Saved(tag, functions.used, followed, new VFXGraph(false), String.valueOf(e.getMessage()));
        } finally {
            OPEN.remove(path);
        }
        CACHE.keySet().removeIf(cached -> tag(cached) == null);
        CACHE.put(path, saved);
        return saved;
    }

    /** Reads one more of the graphs, so that whoever wants to list what is in all of them does not have to wait. */
    public static void readAhead() {
        for (var entry : VFXGraphResource.INSTANCE.getResourceInstance().listAllResourceEntries()) {
            if (!READ_AHEAD.add(entry.path()) || CACHE.containsKey(entry.path())) continue;
            get(entry.path());
            return;
        }
    }

    /** As it was saved. */
    @Nullable
    public static CompoundTag tag(IResourcePath path) {
        return VFXGraphResource.INSTANCE.getResourceInstance().getResource(path);
    }

    public static void clear() {
        CACHE.clear();
        READ_AHEAD.clear();
    }

    /** Finds the shader functions a graph uses outside of the editor, and remembers which. */
    private static final class Functions implements IGraphReferenceResolver {
        private final Map<IResourcePath, CompoundTag> used = new HashMap<>();

        @Nullable
        private static CompoundTag saved(IResourcePath path) {
            return PhotonShaderFunctionGraphResource.INSTANCE.getResourceInstance().getResource(path);
        }

        @Override
        @Nullable
        public Graph resolve(IResourcePath path) {
            if (path == null) return null;
            var tag = saved(path);
            used.put(path, tag);
            if (tag == null) return null;
            var function = PhotonShaderFunctionGraphResource.INSTANCE.createGraph();
            function.graphModel.setReferenceResolver(this);
            function.graphModel.deserializeNBT(Platform.getFrozenRegistry(), tag);
            function.graphModel.setReferenceResolver(this);
            return function;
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
