package com.lowdragmc.photon.client.vfx.runtime;

import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gpu.FixedKernels;
import com.lowdragmc.photon.client.gpu.GpuSort;
import com.lowdragmc.photon.client.gpu.ShaderSource;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.compiler.VFXCompiler;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXLibrary.Saved;
import com.lowdragmc.photon.client.vfx.graph.VFXLibrary;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import com.lowdragmc.photon.client.vfx.graph.group.VFXGroups;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import net.minecraft.Util;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

/** The programs of the graph library. Everything playing a graph shares one; saving the graph replaces it. */
public final class VFXPrograms {

    /**
     * @param saved     what it was built from, null when that is in no library
     * @param libraries the other graphs it has modules of the same way, null for one that is missing
     */
    public record Entry(@Nullable Saved saved, Map<IResourcePath, Saved> libraries, VFXGraph graph, VFXProgram program) {
        private boolean isCurrent(IResourcePath path) {
            return saved != null && VFXLibrary.areCurrent(Map.of(path, saved)) && VFXLibrary.areCurrent(libraries);
        }

        /** Whether it stands for one that is still being read. */
        public boolean isUnderWay() {
            return this == UNDER_WAY;
        }
    }

    /** What a thread beside the game has made of a graph: all but what needs the driver. */
    private record Read(@Nullable Saved saved, Map<IResourcePath, Saved> libraries, @Nullable CompiledVFX compiled, Map<String, String> kernels,
                        Map<IResourcePath, Saved> graphs) {
        private static Read of(IResourcePath path) {
            return VFXLibrary.apart(graphs -> {
                var saved = VFXLibrary.get(path);
                if (saved == null) return new Read(null, Map.of(), null, Map.of(), Map.of());
                var compiled = saved.problem() == null ? VFXCompiler.compile(saved.graph()) : null;
                return new Read(saved, VFXGroups.usedBy(saved.graph()).libraries(), compiled, compiled == null ? Map.of() : VFXProgram.sources(compiled), graphs);
            });
        }

        /** Until it is saved again: whoever asks in every frame must not have it read in every frame. */
        private static Read failed(@Nullable CompoundTag tag, String problem) {
            return new Read(tag == null ? null : new Saved(tag, Map.of(), Map.of(), new VFXGraph(false), problem), Map.of(), null, Map.of(), Map.of());
        }

        private Entry begin() {
            var problem = Objects.requireNonNull(saved).problem();
            return new Entry(saved, libraries, saved.graph(), compiled == null ? VFXProgram.failed(String.valueOf(problem)) : VFXProgram.build(compiled, kernels));
        }
    }

    private static final Entry UNDER_WAY = new Entry(null, Map.of(), new VFXGraph(false), VFXProgram.underWay());
    private static final Map<IResourcePath, Entry> CACHE = new HashMap<>();
    private static final Map<IResourcePath, CompletableFuture<Read>> READING = new HashMap<>();
    private static final Set<IResourcePath> MISSING = new HashSet<>();

    private VFXPrograms() {
    }

    /** Reads and compiles it at once, which holds the game up for as long as that takes. */
    @Nullable
    public static Entry get(@Nullable IResourcePath path) {
        if (path == null) return null;
        var entry = CACHE.get(path);
        if (entry != null && entry.isCurrent(path)) return entry;
        var saved = VFXLibrary.get(path);
        if (saved == null) {
            CACHE.remove(path);
            return null;
        }
        return remember(path, new Entry(saved, VFXGroups.usedBy(saved.graph()).libraries(), saved.graph(),
                saved.problem() == null ? VFXProgram.build(saved.graph()) : VFXProgram.failed(saved.problem())));
    }

    /** The same beside the game: {@link Entry#isUnderWay} until it is there. */
    @Nullable
    public static Entry ask(@Nullable IResourcePath path) {
        if (path == null) return null;
        if (VFXProgram.waits()) return get(path);
        var entry = CACHE.get(path);
        if (entry != null && entry.isCurrent(path)) return entry;
        if (MISSING.contains(path)) {
            if (VFXLibrary.tag(path) == null) return null;
            MISSING.remove(path);
        }
        var reading = READING.get(path);
        if (reading == null) {
            READING.put(path, CompletableFuture.supplyAsync(() -> Read.of(path), Util.backgroundExecutor()));
            return UNDER_WAY;
        }
        if (!reading.isDone()) return UNDER_WAY;
        READING.remove(path);
        Read read;
        try {
            read = reading.join();
        } catch (CompletionException e) {
            Photon.LOGGER.error("VFX graph {} does not load", path, e.getCause());
            read = Read.failed(VFXLibrary.tag(path), String.valueOf(e.getCause()));
        }
        if (read.saved == null) {
            CACHE.remove(path);
            MISSING.add(path);
            return null;
        }
        VFXLibrary.adopt(read.graphs);
        return remember(path, read.begin());
    }

    private static Entry remember(IResourcePath path, Entry entry) {
        CACHE.keySet().removeIf(cached -> VFXLibrary.tag(cached) == null);
        CACHE.put(path, entry);
        return entry;
    }

    /** Loads the classes that any graph needs, so that the first one is there sooner. */
    public static void warm() {
        CompletableFuture.runAsync(() -> VFXCompiler.compile(VFXPresets.all().get(VFXPresets.FIRST).get()), Util.backgroundExecutor()).exceptionally(e -> {
            Photon.LOGGER.warn("Failed to load the classes of vfx graphs ahead", e);
            return null;
        });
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
        READING.clear();
        MISSING.clear();
        VFXLibrary.clear();
        ShaderSource.reload();
        GpuSort.reload();
        FixedKernels.reload();
    }
}
