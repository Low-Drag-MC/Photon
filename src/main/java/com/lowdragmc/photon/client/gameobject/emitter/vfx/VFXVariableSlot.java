package com.lowdragmc.photon.client.gameobject.emitter.vfx;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandle;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.photon.client.fx.timeline.property.ConfigValueType;
import com.lowdragmc.photon.client.gameobject.RuntimeValue;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.HDRColorFunction;
import java.util.function.Supplier;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * An exposed variable of a graph as a timeline drives it. Timelines deal in number functions and graphs in plain
 * values, so it is told and asked in the former and hands the latter to the effect.
 */
public final class VFXVariableSlot extends RuntimeValue<Object> {

    VFXVariableSlot(ConfigValueType type, Supplier<Object> graphValue) {
        super(() -> fromGraph(type, graphValue.get()));
    }

    /** How a timeline would animate a variable of that type, null when it cannot. */
    @Nullable
    static ConfigValueType typeOf(TypeHandle type) {
        if (type.equals(TypeHandles.FLOAT)) return ConfigValueType.FLOAT;
        if (type.equals(TypeHandles.INT)) return ConfigValueType.INT;
        if (type.equals(TypeHandles.BOOL)) return ConfigValueType.BOOL;
        if (type.equals(TypeHandles.COLOR) || type.equals(TypeHandles.HDR_COLOR)) return ConfigValueType.COLOR;
        return type.resolve() == Vector3f.class ? ConfigValueType.NUMBER_FUNCTION3 : null;
    }

    private static Object fromGraph(ConfigValueType type, @Nullable Object value) {
        return switch (type) {
            case FLOAT -> value instanceof Number number ? number.floatValue() : 0f;
            case INT -> value instanceof Number number ? number.intValue() : 0;
            case BOOL -> value instanceof Boolean flag && flag;
            case NUMBER_FUNCTION3 -> value instanceof Vector3f v ? new NumberFunction3(v.x, v.y, v.z) : new NumberFunction3(0, 0, 0);
            default -> NumberFunction.color(value instanceof HDRColor hdr ? hdr.toARGB()
                    : value instanceof Integer argb ? argb : -1);
        };
    }

    /** The value for the graph, null while no timeline sets one. */
    @Nullable
    Object graphValue() {
        if (!isOverridden()) return null;
        return switch (get()) {
            case NumberFunction3 functions -> functions.get(0f, () -> 0f);
            case HDRColorFunction hdr -> {
                var color = new Vector4f();
                hdr.sampleHDR(0f, () -> 0f, color);
                yield color;
            }
            case NumberFunction function -> function.get(0f, () -> 0f).intValue();
            case Object value -> value;
        };
    }
}
