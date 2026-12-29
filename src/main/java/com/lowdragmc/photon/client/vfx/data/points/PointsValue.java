package com.lowdragmc.photon.client.vfx.data.points;

import com.lowdragmc.photon.client.vfx.data.SourceValue;
import com.mojang.serialization.Codec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

public final class PointsValue extends SourceValue<PointFile> {
    public static final Codec<PointsValue> CODEC = codec(PointsValue::new);
    @Nullable
    private static PointsValue initial;

    private PointsValue(CompoundTag tag) {
        super(tag);
    }

    public PointsValue(PointFile file) {
        this((CompoundTag) PointFile.CODEC.encodeStart(NbtOps.INSTANCE, file).result().orElseGet(CompoundTag::new));
    }

    public PointsValue(ResourceLocation file) {
        this(new PointFile(file));
    }

    public static PointsValue defaultValue() {
        if (initial == null) initial = new PointsValue(new PointFile());
        return initial;
    }

    @Override
    protected PointFile read(CompoundTag tag) {
        return PointFile.CODEC.parse(NbtOps.INSTANCE, tag).result().orElseGet(PointFile::new);
    }
}
