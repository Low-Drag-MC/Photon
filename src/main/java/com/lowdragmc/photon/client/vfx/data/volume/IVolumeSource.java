package com.lowdragmc.photon.client.vfx.data.volume;

import com.lowdragmc.lowdraglib2.configurator.IConfigurable;
import com.lowdragmc.lowdraglib2.registry.ILDLRegisterClient;
import com.lowdragmc.lowdraglib2.syncdata.IPersistedSerializable;
import com.lowdragmc.lowdraglib2.utils.PersistedParser;
import com.lowdragmc.photon.PhotonRegistries;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import org.jetbrains.annotations.Nullable;

/** A mod adds one with {@code @LDLRegisterClient(registry = "photon:volume_source")}. */
public interface IVolumeSource extends IConfigurable, IPersistedSerializable, ILDLRegisterClient<IVolumeSource, Supplier<IVolumeSource>> {
    Codec<IVolumeSource> CODEC = PhotonRegistries.VOLUME_SOURCES.optionalCodec().dispatch(ILDLRegisterClient::getRegistryHolderOptional,
            optional -> optional.map(holder -> PersistedParser.createCodec(holder.value()).fieldOf("data"))
                    .orElseGet(() -> MapCodec.unit(MeshVolumeSource::new)));

    /** What it gives; null while it is still being made. Asked for every frame, so what takes time goes elsewhere. */
    @Nullable
    Volume get();

    /** Whether {@link #get} has nothing to give yet, which it is asked for by this as well. False when it never will. */
    default boolean isUnderWay() {
        return false;
    }

    /** The source this one is, or stands for, when it is around something that moves: that is measured on the GPU instead. */
    @Nullable
    default MeshVolumeSource moving() {
        return null;
    }

    default CompoundTag save() {
        return (CompoundTag) CODEC.encodeStart(NbtOps.INSTANCE, this).result().orElse(new CompoundTag());
    }

    static IVolumeSource load(CompoundTag tag) {
        return CODEC.parse(NbtOps.INSTANCE, tag).result().orElseGet(MeshVolumeSource::new);
    }
}
