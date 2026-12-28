package com.lowdragmc.photon.client.vfx.data.volume;

import com.lowdragmc.photon.client.vfx.data.SourceValue;
import com.mojang.serialization.Codec;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

/** A volume as a value of a graph. */
public final class VolumeValue extends SourceValue<IVolumeSource> {
    public static final Codec<VolumeValue> CODEC = codec(VolumeValue::new);
    @Nullable
    private static VolumeValue initial;

    private VolumeValue(CompoundTag tag) {
        super(tag);
    }

    public VolumeValue(IVolumeSource source) {
        this(source.save());
    }

    public static VolumeValue defaultValue() {
        if (initial == null) initial = new VolumeValue(new MeshVolumeSource());
        return initial;
    }

    @Override
    protected IVolumeSource read(CompoundTag tag) {
        return IVolumeSource.load(tag);
    }
}
