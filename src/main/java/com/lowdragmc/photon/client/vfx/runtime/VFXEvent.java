package com.lowdragmc.photon.client.vfx.runtime;

import java.util.Map;
import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * Something a graph's Output Event reported: the particle that set it off, as it was a few frames ago.
 *
 * @param position in the world
 * @param values   its attributes by name, whole numbers as floats
 */
public record VFXEvent(String name, Vector3d position, Map<String, float[]> values) {

    public float value(String attribute) {
        var value = values.get(attribute);
        return value == null ? 0 : value[0];
    }

    /** One of three components, such as {@code velocity}, along the world's axes. */
    public Vector3f vector(String attribute) {
        var value = values.get(attribute);
        return value == null || value.length < 3 ? new Vector3f() : new Vector3f(value[0], value[1], value[2]);
    }
}
