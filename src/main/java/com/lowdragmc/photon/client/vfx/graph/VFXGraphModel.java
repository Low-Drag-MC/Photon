package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.ShaderGraphModelBase;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.graph.Graph;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.graph.CustomGraphModelImpl;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2f;

public class VFXGraphModel extends ShaderGraphModelBase {
    private static final String CONTENT = "_additional";
    private static final String CANVASES = "canvases";
    private static final String PREVIEW = "vfxPreview";
    private static final String PICTURE = "vfxPicture";

    /**
     * For the canvases something was changed on: where the module or section itself is on its own, and what it shares
     * with others. The position of a section is that of its card, a module has none, and a shared node is on several.
     */
    @Getter
    private final Map<UUID, Map<UUID, Vector2f>> canvases = new HashMap<>();

    /** How the editor plays it and from where, which is no part of what it is. */
    @Getter
    @Setter
    private CompoundTag preview = new CompoundTag();

    /** A PNG of it as it was saved. A new one makes nobody save it: see {@link #withPicture}. */
    @Getter
    @Nullable
    private byte[] picture;

    public VFXGraphModel(Graph graph) {
        super(graph);
    }

    @Override
    public boolean canAssignTo(PortModel destination, PortModel source) {
        boolean flow = destination.getDataTypeHandle().equals(TypeHandles.EXECUTION_FLOW);
        if (flow != source.getDataTypeHandle().equals(TypeHandles.EXECUTION_FLOW)) return false;
        if (!flow) return super.canAssignTo(destination, source);
        var target = VFXContext.of(destination.getNodeModel());
        return target != null && target.acceptsFlow(source);
    }

    @Override
    public Tag serializeAdditionalNBT(HolderLookup.@NotNull Provider provider) {
        var tag = (CompoundTag) super.serializeAdditionalNBT(provider);
        if (!preview.isEmpty()) tag.put(PREVIEW, preview.copy());
        canvases.keySet().removeIf(place -> getModel(place) == null);
        if (canvases.isEmpty()) return tag;
        var saved = new CompoundTag();
        canvases.forEach((place, nodes) -> {
            var places = new CompoundTag();
            nodes.forEach((node, at) -> places.putIntArray(node.toString(), new int[]{Float.floatToIntBits(at.x), Float.floatToIntBits(at.y)}));
            saved.put(place.toString(), places);
        });
        tag.put(CANVASES, saved);
        return tag;
    }

    @Override
    public void deserializeAdditionalNBT(Tag tag, HolderLookup.@NotNull Provider provider) {
        super.deserializeAdditionalNBT(tag, provider);
        canvases.clear();
        preview = new CompoundTag();
        picture = null;
        if (!(tag instanceof CompoundTag compound)) return;
        if (compound.contains(PICTURE)) picture = compound.getByteArray(PICTURE);
        preview = compound.getCompound(PREVIEW);
        var saved = compound.getCompound(CANVASES);
        for (var place : saved.getAllKeys()) {
            var nodes = new HashMap<UUID, Vector2f>();
            var places = saved.getCompound(place);
            for (var node : places.getAllKeys()) {
                var at = places.getIntArray(node);
                if (at.length == 2) nodes.put(UUID.fromString(node), new Vector2f(Float.intBitsToFloat(at[0]), Float.intBitsToFloat(at[1])));
            }
            canvases.put(UUID.fromString(place), nodes);
        }
    }

    public static CompoundTag withPicture(CompoundTag graph, @Nullable byte[] picture) {
        if (picture != null) graph.getCompound(CONTENT).putByteArray(PICTURE, picture);
        return graph;
    }

    @Nullable
    public static byte[] pictureOf(CompoundTag graph) {
        var content = graph.getCompound(CONTENT);
        return content.contains(PICTURE) ? content.getByteArray(PICTURE) : null;
    }

    /** Leaves out how it is looked at. */
    public static CompoundTag withoutPreview(CompoundTag graph) {
        graph.getCompound(CONTENT).remove(PREVIEW);
        return graph;
    }

    /** A saved graph without where its nodes are, too. It shares the rest with {@code graph}, which stays as it is. */
    public static CompoundTag withoutPlaces(CompoundTag graph) {
        var nodes = new ListTag();
        for (var node : graph.getCompound(CONTENT).getList("nodes", Tag.TAG_COMPOUND)) nodes.add(without((CompoundTag) node, "position"));
        var content = without(graph.getCompound(CONTENT), PREVIEW, CANVASES);
        content.put("nodes", nodes);
        var bare = without(graph);
        bare.put(CONTENT, content);
        return bare;
    }

    private static CompoundTag without(CompoundTag tag, String... keys) {
        var rest = new CompoundTag();
        for (var key : tag.getAllKeys()) {
            if (!List.of(keys).contains(key)) rest.put(key, tag.get(key));
        }
        return rest;
    }

    @Override
    public CustomGraphModelImpl createLocalSubgraphInstance() {
        return createLocalSubgraphInstance(VFXFunctionGraph.class);
    }
}
