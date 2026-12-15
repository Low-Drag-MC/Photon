package com.lowdragmc.photon.client.compat.iris;

/**
 * One {@code colortexK} as a cut sees it: the half of the ping-pong pair that the pass about to
 * run will sample. Writing anywhere else is pointless — the pass either overwrites the other half or
 * nothing reads it.
 *
 * @param colortex       K
 * @param texture        GL texture name of the half the pass reads
 * @param alt            whether that half is Iris' alt texture
 * @param internalFormat GL internal format
 * @param width          size of this target, which {@code size.buffer.colortexK} can make smaller than the window
 * @param height         see {@code width}
 * @param integerFormat  an integer format: float colour and {@code GL_FLOAT} reads do not apply
 */
public record CompositeCutTexture(int colortex, int texture, boolean alt, int internalFormat,
                                  int width, int height, boolean integerFormat) {
}
