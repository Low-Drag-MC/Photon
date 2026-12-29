package com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction;

import com.lowdragmc.lowdraglib2.configurator.IConfigurable;
import com.lowdragmc.lowdraglib2.registry.ILDLRegisterClient;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.syncdata.IPersistedSerializable;
import com.lowdragmc.lowdraglib2.utils.PersistedParser;
import com.lowdragmc.photon.PhotonRegistries;
import com.lowdragmc.photon.client.fx.PreloadContext;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.vfx.runtime.VFXEvent;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;

/**
 * What an emitter does when its graph reports something through an Output Event. A mod adds one with
 * {@code @LDLRegisterClient(registry = "photon:vfx_reaction")}.
 */
public interface IVFXReaction extends IConfigurable, IPersistedSerializable, ILDLRegisterClient<IVFXReaction, Supplier<IVFXReaction>> {
    Codec<IVFXReaction> CODEC = PhotonRegistries.VFX_REACTIONS.optionalCodec().dispatch(ILDLRegisterClient::getRegistryHolderOptional,
            optional -> optional.map(holder -> PersistedParser.createCodec(holder.value()).fieldOf("data"))
                    .orElseGet(() -> MapCodec.unit(SoundReaction::new)));

    /** On the client thread, in the emitter's tick. */
    void react(VFXEmitter emitter, VFXEvent event);

    default void preload(PreloadContext context) {
    }

    /** On the render thread, when an effect begins that may do it any moment: what would hold up the frame it happens in is to be done here. */
    default void warm() {
    }

    default CompoundTag save() {
        return (CompoundTag) CODEC.encodeStart(NbtOps.INSTANCE, this).result().orElse(new CompoundTag());
    }

    static IVFXReaction load(CompoundTag tag) {
        if (tag.isEmpty()) return new SoundReaction();
        if (!PhotonRegistries.VFX_REACTIONS.containKey(tag.getString("type"))) return new UnknownReaction(tag.copy());
        return CODEC.parse(NbtOps.INSTANCE, tag).result().orElseGet(SoundReaction::new);
    }
}
