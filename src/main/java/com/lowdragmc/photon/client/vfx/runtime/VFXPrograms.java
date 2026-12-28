package com.lowdragmc.photon.client.vfx.runtime;

import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.graph.Graph;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.GraphResource;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.IGraphReferenceResolver;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gpu.GpuSort;
import com.lowdragmc.photon.client.vfx.data.NeighborData;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.gui.editor.resource.PhotonShaderFunctionGraphResource;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

/** The programs of the graph library. Everything playing a graph shares one; saving the graph replaces it. */
public final class VFXPrograms {

    /**
     * @param source    the saved graph it was built from; the library hands out another tag once it is saved again
     * @param functions the shader functions in it the same way, null for one that is missing
     */
    public record Entry(@Nullable CompoundTag source, Map<IResourcePath, CompoundTag> functions, VFXGraph graph, VFXProgram program) {
        private boolean isCurrent(@Nullable CompoundTag tag) {
            if (source != tag) return false;
            for (var function : functions.entrySet()) {
                if (Functions.saved(function.getKey()) != function.getValue()) return false;
            }
            return true;
        }
    }

    private static final Map<IResourcePath, Entry> CACHE = new HashMap<>();

    private VFXPrograms() {
    }

    @Nullable
    public static Entry get(@Nullable IResourcePath path) {
        if (path == null) return null;
        var tag = VFXGraphResource.INSTANCE.getResourceInstance().getResource(path);
        var entry = CACHE.get(path);
        if (entry != null && entry.isCurrent(tag)) return entry;
        if (tag == null) {
            CACHE.remove(path);
            return null;
        }
        var functions = new Functions();
        try {
            var graph = VFXGraphResource.INSTANCE.deserializeGraphResource(tag, functions);
            entry = new Entry(tag, functions.used, graph, VFXProgram.build(graph));
        } catch (RuntimeException e) {
            Photon.LOGGER.error("VFX graph {} does not load", path, e);
            entry = new Entry(tag, functions.used, new VFXGraph(false), VFXProgram.failed(String.valueOf(e.getMessage())));
        }
        CACHE.keySet().removeIf(cached -> VFXGraphResource.INSTANCE.getResourceInstance().getResource(cached) == null);
        CACHE.put(path, entry);
        return entry;
    }

    /** For a graph that is in no library, or not as it is there. */
    public static Entry build(VFXGraph graph) {
        return new Entry(null, Map.of(), graph, VFXProgram.build(graph));
    }

    /** For a resource reload: the libraries the kernels include may have changed. */
    public static void reload() {
        CACHE.clear();
        GpuSort.reload();
        NeighborData.reload();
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
