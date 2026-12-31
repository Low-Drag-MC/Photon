package com.lowdragmc.photon.client.vfx.data.volume;

import com.lowdragmc.photon.client.vfx.data.SourceValue;
import com.lowdragmc.photon.client.vfx.data.VFXInput;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import com.mojang.serialization.Codec;
import net.minecraft.nbt.CompoundTag;
import java.util.function.Function;
import org.jetbrains.annotations.Nullable;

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

    /** What {@code input} is given; code may give it the source itself, one that cannot be saved. */
    public static IVolumeSource of(VFXInput input, @Nullable VFXInstance instance) {
        return of(input, instance == null ? any -> null : instance::value);
    }

    static IVolumeSource of(VFXInput input, Function<String, Object> values) {
        var given = input.of(values, Object.class, defaultValue());
        return given instanceof IVolumeSource own ? own : (given instanceof VolumeValue value ? value : defaultValue()).source();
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
