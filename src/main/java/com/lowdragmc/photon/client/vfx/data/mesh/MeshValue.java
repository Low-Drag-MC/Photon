package com.lowdragmc.photon.client.vfx.data.mesh;

import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.JsonModelSource;
import com.lowdragmc.photon.client.vfx.data.SourceValue;
import com.mojang.serialization.Codec;
import net.minecraft.nbt.CompoundTag;

/** A mesh as a value of a graph. */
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

    @Override
    protected IModelSource read(CompoundTag tag) {
        return IModelSource.deserializeWrapper(tag);
    }
}
