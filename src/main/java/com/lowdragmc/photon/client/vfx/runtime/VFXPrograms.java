package com.lowdragmc.photon.client.vfx.runtime;

import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.photon.client.gpu.FixedKernels;
import com.lowdragmc.photon.client.gpu.GpuSort;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.compiler.VFXCompiler;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXLibrary.Saved;
import com.lowdragmc.photon.client.vfx.graph.VFXLibrary;
import com.lowdragmc.photon.client.vfx.graph.group.VFXGroups;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.Nullable;

/** The programs of the graph library. Everything playing a graph shares one; saving the graph replaces it. */
public final class VFXPrograms {

    /**
     * @param saved     what it was built from, null when that is in no library
     * @param libraries the other graphs it has modules of the same way, null for one that is missing
     */
    public record Entry(@Nullable Saved saved, Map<IResourcePath, Saved> libraries, VFXGraph graph, VFXProgram program) {
        private boolean isCurrent(Saved now) {
            if (saved != now) return false;
            for (var library : libraries.entrySet()) {
                if (VFXLibrary.get(library.getKey()) != library.getValue()) return false;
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
        var saved = VFXLibrary.get(path);
        if (saved == null) {
            CACHE.remove(path);
            return null;
        }
        var entry = CACHE.get(path);
        if (entry != null && entry.isCurrent(saved)) return entry;
        entry = new Entry(saved, VFXGroups.usedBy(saved.graph()).libraries(), saved.graph(),
                saved.problem() == null ? VFXProgram.build(saved.graph()) : VFXProgram.failed(saved.problem()));
        CACHE.keySet().removeIf(cached -> VFXGraphResource.INSTANCE.getResourceInstance().getResource(cached) == null);
        CACHE.put(path, entry);
        return entry;
    }

    /** For a graph that is in no library, or not as it is there. */
    public static Entry build(VFXGraph graph) {
        return new Entry(null, Map.of(), graph, VFXProgram.build(graph));
    }

    public static Entry build(VFXGraph graph, CompiledVFX compiled) {
        return new Entry(null, Map.of(), graph, VFXProgram.build(compiled));
    }

    /** The same with particles that can be told apart: {@link VFXAttributes#PARTICLE_ID} is always stored. */
    public static Entry identified(Entry entry) {
        return new Entry(null, Map.of(), entry.graph, VFXProgram.build(VFXCompiler.compile(entry.graph, Set.of(VFXAttributes.PARTICLE_ID))));
    }

    /** For a resource reload: the libraries the kernels include may have changed. */
    public static void reload() {
        CACHE.clear();
        VFXLibrary.clear();
        GpuSort.reload();
        FixedKernels.reload();
    }
}
