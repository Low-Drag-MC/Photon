package com.lowdragmc.photon.client.gameobject.emitter.data.material.kila;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.registry.AutoRegistry;
import com.lowdragmc.lowdraglib2.syncdata.AccessorRegistries;
import com.lowdragmc.lowdraglib2.syncdata.accessor.direct.CustomDirectAccessor;
import com.lowdragmc.lowdraglib2.syncdata.accessor.direct.EnumAccessor;
import com.lowdragmc.lowdraglib2.syncdata.accessor.direct.PrimitiveAccessor;
import com.lowdragmc.lowdraglib2.syncdata.accessor.readonly.ValueIOSerializableReadOnlyAccessor;
import com.lowdragmc.lowdraglib2.utils.LDLibExtraCodecs;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.PhotonRegistries;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.IMaterial;
import com.mojang.serialization.Codec;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ExtraCodecs;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.joml.Vector4f;
import org.joml.Vector4fc;

/** What a KilaMaterial needs without a bootstrapped game: the material registry and the persisted-field accessors. */
final class KilaTestSupport {
    private static boolean ready;

    private KilaTestSupport() {
    }

    static synchronized void ensure() {
        if (PhotonRegistries.MATERIALS == null) {
            PhotonRegistries.MATERIALS = AutoRegistry.LDLibRegisterClient.create(Photon.id("material"), IMaterial.class,
                    AutoRegistry::noArgsCreator);
        }
        if (ready) return;
        // AccessorRegistries.init() reads the built-in registries, which need the game bootstrapped
        AccessorRegistries.registerAccessor(PrimitiveAccessor.of(Codec.INT, ByteBufCodecs.VAR_INT, int.class, Integer.class), -1);
        AccessorRegistries.registerAccessor(PrimitiveAccessor.of(Codec.LONG, ByteBufCodecs.VAR_LONG, long.class, Long.class), -1);
        AccessorRegistries.registerAccessor(PrimitiveAccessor.of(Codec.FLOAT, ByteBufCodecs.FLOAT, float.class, Float.class), -1);
        AccessorRegistries.registerAccessor(PrimitiveAccessor.of(Codec.BOOL, ByteBufCodecs.BOOL, boolean.class, Boolean.class), -1);
        AccessorRegistries.registerAccessor(PrimitiveAccessor.of(Codec.STRING, ByteBufCodecs.STRING_UTF8, String.class), -1);
        AccessorRegistries.registerAccessor(new EnumAccessor(), -1);
        AccessorRegistries.registerAccessor(CustomDirectAccessor.builder(HDRColor.class).codec(HDRColor.CODEC)
                .streamCodec(HDRColor.STREAM_CODEC).copyMark(HDRColor::new).build(), 100);
        AccessorRegistries.registerAccessor(CustomDirectAccessor.builder(Identifier.class).codec(Identifier.CODEC)
                .streamCodec(Identifier.STREAM_CODEC).build(), 100);
        AccessorRegistries.registerAccessor(CustomDirectAccessor.builder(Vector2f.class).codec(LDLibExtraCodecs.VECTOR2F)
                .streamCodec(ByteBufCodecs.fromCodec(LDLibExtraCodecs.VECTOR2F, NbtAccounter::defaultQuota)).copyMark(Vector2f::new).build(), 1000);
        AccessorRegistries.registerAccessor(CustomDirectAccessor.builder(Vector3fc.class, true).codec(ExtraCodecs.VECTOR3F)
                .streamCodec(ByteBufCodecs.VECTOR3F).copyMark(Vector3f::new).build(), 1000);
        AccessorRegistries.registerAccessor(CustomDirectAccessor.builder(Vector4fc.class, true).codec(ExtraCodecs.VECTOR4F)
                .streamCodec(ByteBufCodecs.fromCodec(ExtraCodecs.VECTOR4F, NbtAccounter::defaultQuota)).copyMark(Vector4f::new).build(), 1000);
        AccessorRegistries.registerAccessor(new ValueIOSerializableReadOnlyAccessor(), 2000);
        ready = true;
    }
}
