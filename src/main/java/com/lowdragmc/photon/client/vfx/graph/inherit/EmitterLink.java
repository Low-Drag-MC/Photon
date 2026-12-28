package com.lowdragmc.photon.client.vfx.graph.inherit;

import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import org.jetbrains.annotations.Nullable;

/**
 * The emitter of the library that another one follows, as it was when the two were last brought together. Where the
 * one that has the link differs from that, it goes its own way.
 *
 * @param parts its sections, each followed by its modules
 */
public record EmitterLink(@Nullable IResourcePath vfxGraph, UUID id, String name, List<Part> parts) {
    /**
     * @param own     what it is in the emitter that follows; none when that did without it already
     * @param section what a module is in
     * @param values  the {@link Fingerprints} of its settings
     */
    public record Part(UUID id, Optional<UUID> own, Optional<UUID> section, String kind, Map<String, String> values) {
        public static final Codec<Part> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.STRING_CODEC.fieldOf("id").forGetter(Part::id),
                UUIDUtil.STRING_CODEC.optionalFieldOf("own").forGetter(Part::own),
                UUIDUtil.STRING_CODEC.optionalFieldOf("section").forGetter(Part::section),
                Codec.STRING.fieldOf("kind").forGetter(Part::kind),
                Codec.unboundedMap(Codec.STRING, Codec.STRING).fieldOf("values").forGetter(Part::values)).apply(instance, Part::new));

        Part owned(Optional<UUID> own) {
            return new Part(id, own, section, kind, values);
        }

        Part with(Map<String, String> values) {
            return new Part(id, own, section, kind, values);
        }
    }

    public static final EmitterLink NONE = new EmitterLink(null, new UUID(0, 0), "", List.of());

    /** The exporter of effect packs finds the graph by the name of the field. */
    public static final Codec<EmitterLink> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            IResourcePath.CODEC.optionalFieldOf("vfxGraph").forGetter(link -> Optional.ofNullable(link.vfxGraph)),
            UUIDUtil.STRING_CODEC.fieldOf("id").forGetter(EmitterLink::id),
            Codec.STRING.optionalFieldOf("name", "").forGetter(EmitterLink::name),
            Part.CODEC.listOf().optionalFieldOf("parts", List.of()).forGetter(EmitterLink::parts))
            .apply(instance, (graph, id, name, parts) -> new EmitterLink(graph.orElse(null), id, name, parts)));

    public EmitterLink {
        parts = List.copyOf(parts);
    }

    public boolean exists() {
        return vfxGraph != null;
    }

    /** That of a copy, by what its nodes became. */
    public EmitterLink copied(Map<UUID, AbstractNodeModel> copies) {
        return new EmitterLink(vfxGraph, id, name, parts.stream().map(part -> part.owned(part.own.map(copies::get).map(AbstractNodeModel::getUid))).toList());
    }
}
