package com.lowdragmc.photon.client.vfx.data;


/**
 * The frame as it is when effects move on: everything solid, and what else was drawn before particles.
 *
 * @param depthScale the part of the depth texture in use, for a shader pack that renders smaller than the screen
 */
public record VFXScene(int color, int depth, float depthScale) {
}
