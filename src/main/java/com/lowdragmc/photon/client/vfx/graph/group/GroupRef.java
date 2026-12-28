package com.lowdragmc.photon.client.vfx.graph.group;

import com.lowdragmc.lowdraglib2.editor.resource.BuiltinPath;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.photon.client.vfx.graph.Choices;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * Which module group a {@link GroupBlock} uses. The inputs it had when that was last looked up are kept along, for the
 * block to have its ports even where the group is not to be found.
 *
 * @param vfxGraph the library graph it is in, null for the one the block is in
 */
public record GroupRef(@Nullable IResourcePath vfxGraph, UUID id, String name, List<Input> inputs) {
    /** @param type one of {@link GroupInputNode#TYPES} */
    public record Input(String name, String type) {
        public static final Codec<Input> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.fieldOf("name").forGetter(Input::name),
                Codec.STRING.fieldOf("type").forGetter(Input::type)).apply(instance, Input::new));
    }

    public static final GroupRef NONE = new GroupRef(null, new UUID(0, 0), "", List.of());

    /** The exporter of effect packs finds the graph by the name of the field. */
    public static final Codec<GroupRef> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            IResourcePath.CODEC.optionalFieldOf("vfxGraph").forGetter(ref -> Optional.ofNullable(ref.vfxGraph)),
            UUIDUtil.STRING_CODEC.fieldOf("id").forGetter(GroupRef::id),
            Codec.STRING.optionalFieldOf("name", "").forGetter(GroupRef::name),
            Input.CODEC.listOf().optionalFieldOf("inputs", List.of()).forGetter(GroupRef::inputs))
            .apply(instance, (graph, id, name, inputs) -> new GroupRef(graph.orElse(null), id, name, inputs)));

    public GroupRef {
        inputs = List.copyOf(inputs);
    }

    /** The groups that come with Photon are called what the player's language calls them. */
    public Component label() {
        return isBuiltIn() ? Component.translatableWithFallback("vfx.group." + name, name) : Component.literal(name);
    }

    public Component label(Input input) {
        return isBuiltIn() ? Choices.field(input.name) : Component.literal(input.name);
    }

    private boolean isBuiltIn() {
        return vfxGraph instanceof BuiltinPath;
    }
}
