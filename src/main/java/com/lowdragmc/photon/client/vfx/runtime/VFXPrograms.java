package com.lowdragmc.photon.client.vfx.runtime;

import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.graph.Graph;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.GraphResource;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.IGraphReferenceResolver;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gpu.GpuSort;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.gui.editor.resource.PhotonShaderFunctionGraphResource;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

/** The programs of the graph library. Everything playing a graph shares one; saving the graph replaces it. */
public final class VFXPrograms {

    /** @param source the saved graph it was built from; the library hands out another tag once it is saved again */
    public record Entry(@Nullable CompoundTag source, VFXGraph graph, VFXProgram program) {
    }

    private static final Map<IResourcePath, Entry> CACHE = new HashMap<>();

    private VFXPrograms() {
    }

    /** Null when there is no such graph. */
    @Nullable
    public static Entry get(@Nullable IResourcePath path) {
        if (path == null) return null;
        var tag = VFXGraphResource.INSTANCE.getResourceInstance().getResource(path);
        var entry = CACHE.get(path);
        if (entry != null && entry.source == tag) return entry;
        if (tag == null) {
            CACHE.remove(path);
            return null;
        }
        try {
            var graph = VFXGraphResource.INSTANCE.deserializeGraphResource(tag, RESOLVER);
            entry = new Entry(tag, graph, VFXProgram.build(graph));
        } catch (RuntimeException e) {
            Photon.LOGGER.error("VFX graph {} does not load", path, e);
            entry = new Entry(tag, new VFXGraph(false), VFXProgram.failed(String.valueOf(e.getMessage())));
        }
        CACHE.put(path, entry);
        return entry;
    }

    /** For a graph that is in no library, or not as it is there. */
    public static Entry build(VFXGraph graph) {
        return new Entry(null, graph, VFXProgram.build(graph));
    }

    /** Forgets every kernel, for a resource reload: the libraries they include may have changed. */
    public static void reload() {
        CACHE.clear();
        GpuSort.reload();
    }

    /** Finds the shader functions a graph uses outside of the editor. */
    private static final IGraphReferenceResolver RESOLVER = new IGraphReferenceResolver() {
        @Override
        @Nullable
        public Graph resolve(IResourcePath path) {
            if (path == null) return null;
            var tag = PhotonShaderFunctionGraphResource.INSTANCE.getResourceInstance().getResource(path);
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
    };
}
