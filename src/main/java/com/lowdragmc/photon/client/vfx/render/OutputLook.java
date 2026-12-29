package com.lowdragmc.photon.client.vfx.render;

import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.IMaterial;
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

    /** The same with one material instead of those it has. {@code blend} goes before what the material has by itself. */
    public OutputLook with(IMaterial material, BlendMode.Preset blend) {
        var setting = copy();
        var slot = new MaterialSetting(material);
        slot.setBlend(blend.create());
        slot.setDepthMask(blend == BlendMode.Preset.OPAQUE);
        var own = material.getPreferredRenderState();
        if (own != null && !(own.blendMode().equals(slot.getBlendMode()) && own.depthMask() == slot.isDepthMask())) {
            slot.setRenderStateSource(MaterialSetting.RenderStateSource.CUSTOM).setCull(own.cull() && !own.backFacesFirst()).setDepthTest(own.depthTest());
        }
        setting.getMaterials().clear();
        setting.getMaterials().add(slot);
        return new OutputLook(setting);
    }

    @Override
    protected VFXOutputSetting read(CompoundTag tag) {
        var setting = new VFXOutputSetting();
        if (!tag.isEmpty()) setting.deserializeNBT(Platform.getFrozenRegistry(), tag);
        return setting;
    }
}
