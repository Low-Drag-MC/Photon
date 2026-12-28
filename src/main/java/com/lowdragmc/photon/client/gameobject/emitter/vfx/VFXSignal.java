package com.lowdragmc.photon.client.gameobject.emitter.vfx;

import net.minecraft.nbt.CollectionTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** The data of a timeline's signal as values for an event. */
final class VFXSignal {
    private VFXSignal() {
    }

    /** A number, or two to four of them in a list as a vector; null for anything else. */
    @Nullable
    static Object value(@Nullable Tag tag) {
        if (tag instanceof NumericTag number) return number.getAsFloat();
        if (!(tag instanceof CollectionTag<?> list) || !list.stream().allMatch(NumericTag.class::isInstance)) return null;
        var numbers = new float[list.size()];
        for (int i = 0; i < numbers.length; i++) numbers[i] = ((NumericTag) list.get(i)).getAsFloat();
        return switch (numbers.length) {
            case 2 -> new Vector2f(numbers[0], numbers[1]);
            case 3 -> new Vector3f(numbers[0], numbers[1], numbers[2]);
            case 4 -> new Vector4f(numbers[0], numbers[1], numbers[2], numbers[3]);
            default -> null;
        };
    }
}
