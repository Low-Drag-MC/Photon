package com.lowdragmc.photon.client.gameobject.emitter.data.model;

import com.lowdragmc.lowdraglib2.configurator.IConfigurable;
import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigList;
import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigNumber;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorSelectorConfigurator;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.photon.PhotonRegistries;
import com.lowdragmc.photon.client.fx.PreloadContext;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshDataConfigurator;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

@OnlyIn(Dist.CLIENT)
@LDLRegisterClient(name = "multi_mesh", registry = "photon:model_source")
public class MultiMeshModelSource implements IModelSource {

    @Getter
    @Setter
    public static final class Entry implements IConfigurable {
        private IModelSource source = new JsonModelSource();

        @Configurable(name = "MultiMesh.weight", tips = "photon.model_source.multi_mesh.weight")
        @ConfigNumber(range = {0, 1000}, wheel = 0.5)
        private float weight = 1f;

        public Entry() {
        }

        public Entry(IModelSource source, float weight) {
            this.source = source == null ? new JsonModelSource() : source;
            this.weight = weight;
        }

        public Entry copy() {
            return new Entry(source.copy(), weight);
        }

        @Override
        public void buildConfigurator(ConfiguratorGroup father) {
            IConfigurable.super.buildConfigurator(father);
            father.addConfigurator(new ConfiguratorSelectorConfigurator<>(
                    "photon.model_source",
                    () -> source.name(),
                    name -> source = PhotonRegistries.MODEL_SOURCES.get(name).value().get(),
                    "json_model",
                    true,
                    PhotonRegistries.MODEL_SOURCES.keys().stream().filter(k -> !k.equals("multi_mesh")).toList(),
                    s -> "photon.model_source." + s,
                    (name, group) -> source.buildConfigurator(group)));
            // drag in or pick a library mesh, kept as a live reference
            father.addConfigurator(new MeshDataConfigurator("MultiMesh.mesh", () -> new MeshData(source),
                    meshData -> source = meshData.getSource(), new MeshData(), true)
                    .setFilter(meshData -> !(meshData.getSource() instanceof MultiMeshModelSource)));
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Entry other)) return false;
            return Float.compare(weight, other.weight) == 0 && Objects.equals(source, other.source);
        }

        @Override
        public int hashCode() {
            return Objects.hash(source, weight);
        }
    }

    private static final IModelSource EMPTY_FALLBACK = new IModelSource() {
        @Override public PhotonMesh getMesh() { return PhotonMesh.EMPTY; }
        @Override public void invalidate() {}
        @Override public IModelSource copy() { return this; }
    };

    @Getter
    @Configurable(name = "MultiMesh.entries", tips = "photon.model_source.multi_mesh.entries", persisted = false)
    @ConfigList(configuratorMethod = "buildEntryConfigurator", addDefaultMethod = "addDefaultEntry")
    private List<Entry> entries = new ArrayList<>();

    public MultiMeshModelSource() {
    }

    public MultiMeshModelSource(List<Entry> entries) {
        this.entries = new ArrayList<>(entries);
    }

    public void addSource(IModelSource source, float weight) {
        entries.add(new Entry(source, weight));
    }

    public int meshCount() {
        return entries.size();
    }

    public IModelSource meshAt(int index) {
        if (entries.isEmpty()) return EMPTY_FALLBACK;
        int clamped = Math.clamp(index, 0, entries.size() - 1);
        var src = sourceOf(entries.get(clamped));
        return src == null ? EMPTY_FALLBACK : src;
    }

    /**
     * The entry's source, or null when it is a multi-mesh itself. Only a library reference can get one in, and
     * one pointing back at its own multi-mesh would recurse once per entry down to the reference depth guard.
     */
    @Nullable
    private static IModelSource sourceOf(Entry entry) {
        var src = entry.getSource();
        return src == null || src.asMultiMesh() != null ? null : src;
    }

    public int pickMeshIndex(TileParticle particle) {
        int n = entries.size();
        if (n <= 1) return 0;
        float total = 0f;
        for (int i = 0; i < n; i++) {
            float w = entries.get(i).getWeight();
            if (Float.isFinite(w) && w > 0f) total += w;
        }
        float r = particle.getMemRandom("multi_mesh_pick");
        if (total <= 0f) {
            return Math.clamp((int) (r * n), 0, n - 1);
        }
        float target = r * total;
        float acc = 0f;
        int lastPositive = 0;
        for (int i = 0; i < n; i++) {
            float w = entries.get(i).getWeight();
            if (Float.isFinite(w) && w > 0f) {
                lastPositive = i;
                acc += w;
                if (target < acc) return i;
            }
        }
        return lastPositive;
    }

    public static int resolvedMeshIndex(@Nullable IModelSource source, TileParticle particle) {
        var multi = source == null ? null : source.asMultiMesh();
        return multi != null ? multi.pickMeshIndex(particle) : 0;
    }

    @Override
    public MultiMeshModelSource asMultiMesh() {
        return this;
    }

    @Override
    public PhotonMesh getMesh() {
        for (var entry : entries) {
            var src = sourceOf(entry);
            if (src != null) {
                var mesh = src.getMesh();
                if (!mesh.isEmpty()) return mesh;
            }
        }
        return PhotonMesh.EMPTY;
    }

    @Override
    public boolean hasAtlasUV() {
        var src = entries.isEmpty() ? null : sourceOf(entries.getFirst());
        return src != null && src.hasAtlasUV();
    }

    @Override
    @Nullable
    public IDynamicMesh asDynamic() {
        var src = entries.size() == 1 ? sourceOf(entries.getFirst()) : null;
        return src != null ? src.asDynamic() : null;
    }

    @Override
    @Nullable
    public VertexAnimation vertexAnimation() {
        var src = entries.size() == 1 ? sourceOf(entries.getFirst()) : null;
        return src != null ? src.vertexAnimation() : null;
    }

    @Override
    public void preload(PreloadContext context) {
        for (var entry : entries) {
            var src = sourceOf(entry);
            if (src != null) src.preload(context);
        }
    }

    @Override
    public void invalidate() {
        for (var entry : entries) {
            var src = sourceOf(entry);
            if (src != null) {
                src.invalidate();
            }
        }
    }

    @Override
    public IModelSource copy() {
        var list = new ArrayList<Entry>(entries.size());
        for (var entry : entries) {
            list.add(entry.copy());
        }
        return new MultiMeshModelSource(list);
    }

    @Override
    public Tag serializeAdditionalNBT(HolderLookup.@NotNull Provider provider) {
        var tag = new CompoundTag();
        var list = new ListTag();
        for (var entry : entries) {
            var item = new CompoundTag();
            item.putFloat("weight", entry.getWeight());
            var wrapped = entry.getSource() != null ? entry.getSource().serializeWrapper() : null;
            if (wrapped != null) {
                item.put("source", wrapped);
            }
            list.add(item);
        }
        tag.put("entries", list);
        return tag;
    }

    @Override
    public void deserializeAdditionalNBT(Tag tag, HolderLookup.@NotNull Provider provider) {
        entries.clear();
        if (!(tag instanceof CompoundTag compound)) return;
        var list = compound.getList("entries", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            var item = list.getCompound(i);
            float w = item.contains("weight") ? item.getFloat("weight") : 1f;
            var src = item.contains("source", Tag.TAG_COMPOUND)
                    ? IModelSource.deserializeWrapper(item.getCompound("source"))
                    : new JsonModelSource();
            if (src instanceof MultiMeshModelSource) {
                src = new JsonModelSource();
            }
            entries.add(new Entry(src, w));
        }
    }

    private Entry addDefaultEntry() {
        return new Entry();
    }

    private Configurator buildEntryConfigurator(Supplier<Entry> getter, Consumer<Entry> setter) {
        var instance = getter.get();
        if (instance != null && instance.createDirectConfigurator() instanceof ConfiguratorGroup group) {
            group.setCollapse(false);
            group.lineContainer.setDisplay(false);
            return group;
        }
        return new Configurator();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof MultiMeshModelSource other)) return false;
        return Objects.equals(entries, other.entries);
    }

    @Override
    public int hashCode() {
        return Objects.hash(entries);
    }
}
