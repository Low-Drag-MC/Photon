package com.lowdragmc.photon.client.vfx.data;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslFormat;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import java.util.Arrays;
import java.util.Map;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/** Inputs with one value for all particles, which is known without asking any of them: typed there, or a variable of the effect. */
public record SharedInputs(Map<String, VFXInput> inputs) {
    /** Whether effects can have values of their own here. */
    public boolean vary() {
        return inputs.values().stream().anyMatch(input -> input.variable() != null);
    }

    public float number(VFXInstance instance, String input, float least, float most) {
        return Mth.clamp(components(instance, input, GlslType.FLOAT)[0], least, most);
    }

    /** @param instance may be null for inputs that no effect has a say in, see {@link #vary} */
    public Vector3f vector(@Nullable VFXInstance instance, String input) {
        return new Vector3f(components(instance, input, GlslType.VEC3));
    }

    public Vector3f color(VFXInstance instance, String input) {
        var color = components(instance, input, GlslType.VEC4);
        return new Vector3f(color[0], color[1], color[2]);
    }

    private float[] components(@Nullable VFXInstance instance, String input, GlslType type) {
        var given = inputs.get(input);
        var value = given == null ? null : given.of(instance, Object.class, 0f);
        var components = GlslFormat.components(value, type);
        // one number stands for all of a vector, but for a colour, which is one as well
        if (type.isFloatVector() && value instanceof Number number && !(type == GlslType.VEC4 && value instanceof Integer)) Arrays.fill(components, number.floatValue());
        for (int i = 0; i < components.length; i++) {
            if (!Float.isFinite(components[i])) components[i] = 0;
        }
        return components;
    }
}
