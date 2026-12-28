package com.lowdragmc.photon.client.vfx.data;

import org.joml.Vector4f;

/**
 * The frame as it is when effects move on: everything solid, and what else was drawn before particles.
 *
 * @param part       where in its textures it is: x, y, width and height, from 0 to 1
 * @param depthScale the part of the depth texture in use, for a shader pack that renders smaller than the screen
 */
public record VFXScene(int color, int depth, Vector4f part, float depthScale) {
    public static final Vector4f ALL = new Vector4f(0, 0, 1, 1);
}
