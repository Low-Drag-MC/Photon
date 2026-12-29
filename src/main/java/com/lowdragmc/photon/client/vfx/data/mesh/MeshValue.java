package com.lowdragmc.photon.client.vfx.data.mesh;

import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.JsonModelSource;
import com.lowdragmc.photon.client.vfx.data.SourceValue;
import com.lowdragmc.photon.client.vfx.data.VFXInput;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import com.mojang.serialization.Codec;
import net.minecraft.nbt.CompoundTag;

public final class MeshValue extends SourceValue<IModelSource> {
    public static final Codec<MeshValue> CODEC = codec(MeshValue::new);
    private static final MeshValue DEFAULT = new MeshValue(new JsonModelSource());

    private MeshValue(CompoundTag tag) {
        super(tag);
    }

    public MeshValue(IModelSource source) {
        this(source.serializeWrapper());
    }

    public static MeshValue defaultValue() {
        return DEFAULT;
    }

    /** What {@code input} is given; code may give it the source itself, one that cannot be saved. */
    public static IModelSource of(VFXInput input, VFXInstance instance) {
        var given = input.of(instance, Object.class, DEFAULT);
        return given instanceof IModelSource own ? own : (given instanceof MeshValue value ? value : DEFAULT).source();
    }

    @Override
    protected IModelSource read(CompoundTag tag) {
        return IModelSource.deserializeWrapper(tag);
    }
}
