package com.lowdragmc.photon.client.vfx.render;

import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.photon.client.vfx.data.SourceValue;
import com.mojang.serialization.Codec;
import net.minecraft.nbt.CompoundTag;

/** How a graph wants one of its outputs drawn, unless the object playing it has settings of its own. */
public final class OutputLook extends SourceValue<VFXOutputSetting> {
    public static final Codec<OutputLook> CODEC = codec(OutputLook::new);
    private static final OutputLook DEFAULT = new OutputLook(new CompoundTag());

    private OutputLook(CompoundTag tag) {
        super(tag);
    }

    public OutputLook(VFXOutputSetting setting) {
        this(setting.serializeNBT(Platform.getFrozenRegistry()));
    }

    public static OutputLook defaultValue() {
        return DEFAULT;
    }

    @Override
    protected VFXOutputSetting read(CompoundTag tag) {
        var setting = new VFXOutputSetting();
        if (!tag.isEmpty()) setting.deserializeNBT(Platform.getFrozenRegistry(), tag);
        return setting;
    }
}
