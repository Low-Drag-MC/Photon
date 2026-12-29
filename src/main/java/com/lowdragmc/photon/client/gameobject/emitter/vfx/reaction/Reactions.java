package com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction;

import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.photon.client.vfx.data.SourceValue;
import com.mojang.serialization.Codec;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/** What an effect does whenever its graph reports something, as the graph has it. The object that plays it can have more. */
public final class Reactions extends SourceValue<List<EventReaction>> {
    public static final Codec<Reactions> CODEC = codec(Reactions::new);
    public static final Reactions NONE = new Reactions(new CompoundTag());
    private static final String LIST = "reactions";

    private Reactions(CompoundTag tag) {
        super(tag);
    }

    public static Reactions of(List<EventReaction> reactions) {
        if (reactions.isEmpty()) return NONE;
        var list = new ListTag();
        for (var reaction : reactions) list.add(reaction.serializeNBT(Platform.getFrozenRegistry()));
        var tag = new CompoundTag();
        tag.put(LIST, list);
        return new Reactions(tag);
    }

    public static Reactions of(IVFXReaction... actions) {
        return of(List.of(actions).stream().map(action -> new EventReaction("", action)).toList());
    }

    @Override
    protected List<EventReaction> read(CompoundTag tag) {
        return tag.getList(LIST, Tag.TAG_COMPOUND).stream().map(each -> {
            var reaction = new EventReaction();
            reaction.deserializeNBT(Platform.getFrozenRegistry(), (CompoundTag) each);
            return reaction;
        }).toList();
    }
}
