package com.lowdragmc.photon.client.vfx.box;

import org.joml.Vector3f;

/**
 * The box around an effect that a gas or a liquid is simulated in. Lengths in blocks, in the space of the particles.
 *
 * @param center from the effect
 * @param cells  along its longest edge
 * @param walls  whether what is in it stays in it
 * @param blocks whether those of the world are in its way
 * @param bodies whether colliders of the effect and entities are, and push it about
 * @param limbs  whether entities are so by each of their limbs, rather than by the box around them
 * @param rigid  whether rigid bodies are, too
 * @param upright whether one in the world turns with the effect about the vertical alone
 */
public record BoxSettings(Vector3f size, Vector3f center, int cells, boolean walls, boolean blocks, boolean bodies, boolean limbs, boolean rigid, boolean upright) {
    public BoxSettings at(Vector3f size, Vector3f center) {
        return new BoxSettings(size.max(new Vector3f(0.1f), new Vector3f()), center, cells, walls, blocks, bodies, limbs, rigid, upright);
    }

    /** The farthest corner from the effect. */
    public float reach() {
        return size.length() / 2 + center.length();
    }

    public float longest() {
        return size.get(size.maxComponent());
    }
}
