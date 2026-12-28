package com.lowdragmc.photon.client.vfx.data;

import com.mojang.serialization.Codec;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector4f;

/**
 * Values that a graph is given together, as many as there are: places to go to, strengths. Code gives an effect its own
 * with {@code instance.set("targets", ListValue.of(places))}.
 *
 * @param items not to be changed
 */
public record ListValue(List<Vector4f> items) {
    public static final int MOST = 4096;
    public static final Codec<ListValue> CODEC = ExtraCodecs.VECTOR4F.listOf().xmap(ListValue::new, ListValue::items);
    public static final ListValue EMPTY = new ListValue(List.of());

    public ListValue {
        items = items.stream().limit(MOST).map(Vector4f::new).toList();
    }

    /** Places, with 1 for the fourth number of each. */
    public static ListValue of(Stream<Vec3> places) {
        return new ListValue(places.map(place -> new Vector4f((float) place.x, (float) place.y, (float) place.z, 1)).toList());
    }
}
