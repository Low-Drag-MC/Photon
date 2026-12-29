package com.lowdragmc.photon.integration;

import com.lowdragmc.lowdraglib2.LDLib2;
import com.lowdragmc.lowdraglib2.plugin.ILDLibPlugin;
import com.lowdragmc.lowdraglib2.plugin.LDLibPlugin;
import com.lowdragmc.lowdraglib2.syncdata.AccessorRegistries;
import com.lowdragmc.lowdraglib2.syncdata.accessor.direct.CustomDirectAccessor;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.IMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.IShape;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction.Reactions;
import com.lowdragmc.photon.client.vfx.data.ListValue;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.data.points.PointsValue;
import com.lowdragmc.photon.client.vfx.data.volume.VolumeValue;
import com.lowdragmc.photon.client.vfx.graph.group.GroupRef;
import com.lowdragmc.photon.client.vfx.graph.inherit.EmitterLink;
import com.lowdragmc.photon.client.vfx.render.OutputLook;
import net.minecraft.network.codec.ByteBufCodecs;

/**
 * @author KilaBash
 * @date 2023/6/4
 * @implNote LDLibPlugin
 */
@LDLibPlugin
public class PhotonLDLibPlugin implements ILDLibPlugin {

    @Override
    public void onLoad() {
        AccessorRegistries.setPriority(1000);
        if (LDLib2.isClient()) {
            AccessorRegistries.registerAccessor(CustomDirectAccessor.builder(NumberFunction.class)
                    .codec(NumberFunction.CODEC)
                    .streamCodec(ByteBufCodecs.fromCodec(NumberFunction.CODEC))
                    .codecMark()
                    .build());
            AccessorRegistries.registerAccessor(CustomDirectAccessor.builder(NumberFunction3.class)
                    .codec(NumberFunction3.CODEC)
                    .streamCodec(ByteBufCodecs.fromCodec(NumberFunction3.CODEC))
                    .codecMark()
                    .build());
            AccessorRegistries.registerAccessor(CustomDirectAccessor.builder(IShape.class)
                    .codec(IShape.CODEC)
                    .streamCodec(ByteBufCodecs.fromCodec(IShape.CODEC))
                    .codecMark()
                    .build());
            AccessorRegistries.registerAccessor(CustomDirectAccessor.builder(IModelSource.class)
                    .codec(IModelSource.CODEC)
                    .streamCodec(ByteBufCodecs.fromCodec(IModelSource.CODEC))
                    .codecMark()
                    .build());
            AccessorRegistries.registerAccessor(CustomDirectAccessor.builder(MeshValue.class)
                    .codec(MeshValue.CODEC)
                    .streamCodec(ByteBufCodecs.fromCodec(MeshValue.CODEC))
                    .copyMark(value -> value)
                    .build());
            AccessorRegistries.registerAccessor(CustomDirectAccessor.builder(VolumeValue.class)
                    .codec(VolumeValue.CODEC)
                    .streamCodec(ByteBufCodecs.fromCodec(VolumeValue.CODEC))
                    .copyMark(value -> value)
                    .build());
            AccessorRegistries.registerAccessor(CustomDirectAccessor.builder(PointsValue.class)
                    .codec(PointsValue.CODEC)
                    .streamCodec(ByteBufCodecs.fromCodec(PointsValue.CODEC))
                    .copyMark(value -> value)
                    .build());
            AccessorRegistries.registerAccessor(CustomDirectAccessor.builder(ListValue.class)
                    .codec(ListValue.CODEC)
                    .streamCodec(ByteBufCodecs.fromCodec(ListValue.CODEC))
                    .copyMark(value -> value)
                    .build());
            AccessorRegistries.registerAccessor(CustomDirectAccessor.builder(GroupRef.class)
                    .codec(GroupRef.CODEC)
                    .streamCodec(ByteBufCodecs.fromCodec(GroupRef.CODEC))
                    .copyMark(value -> value)
                    .build());
            AccessorRegistries.registerAccessor(CustomDirectAccessor.builder(EmitterLink.class)
                    .codec(EmitterLink.CODEC)
                    .streamCodec(ByteBufCodecs.fromCodec(EmitterLink.CODEC))
                    .copyMark(value -> value)
                    .build());
            AccessorRegistries.registerAccessor(CustomDirectAccessor.builder(Reactions.class)
                    .codec(Reactions.CODEC)
                    .streamCodec(ByteBufCodecs.fromCodec(Reactions.CODEC))
                    .copyMark(value -> value)
                    .build());
            AccessorRegistries.registerAccessor(CustomDirectAccessor.builder(OutputLook.class)
                    .codec(OutputLook.CODEC)
                    .streamCodec(ByteBufCodecs.fromCodec(OutputLook.CODEC))
                    .copyMark(value -> value)
                    .build());
            AccessorRegistries.registerAccessor(CustomDirectAccessor.builder(IMaterial.class)
                    .codec(IMaterial.CODEC)
                    .streamCodec(ByteBufCodecs.fromCodec(IMaterial.CODEC))
                    .copyMark(IMaterial::copy)
                    .build());
        }
    }
}
