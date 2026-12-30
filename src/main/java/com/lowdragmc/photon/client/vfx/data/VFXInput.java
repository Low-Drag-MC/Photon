package com.lowdragmc.photon.client.vfx.data;

import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import org.jetbrains.annotations.Nullable;

/**
 * What an input is given whose type GLSL has no values of, a mesh or a volume: an exposed variable, or something fixed.
 *
 * @param fallback the fixed value, or what the variable is while the effect has none of its own for it
 */
public record VFXInput(@Nullable String variable, @Nullable Object fallback) {

    public <T> T of(@Nullable VFXInstance instance, Class<T> type, T otherwise) {
        var own = variable == null || instance == null ? null : instance.value(variable);
        return type.isInstance(own) ? type.cast(own) : type.isInstance(fallback) ? type.cast(fallback) : otherwise;
    }
}
