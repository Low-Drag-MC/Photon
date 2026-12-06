package com.lowdragmc.photon.client.gameobject.particle.renderer;

import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * One billboard as both render paths draw it: a camera-relative center plus either a rotation with a
 * half size (space scale applied after the rotation, in world axes) or, when {@link #explicit}, two world
 * half axes. Corner {@code (cx, cy)} is {@code center + cx * X + cy * Y}.
 */
public final class BillboardQuad {
    public final Vector3f center = new Vector3f();
    public final Quaternionf rotation = new Quaternionf();
    public float sizeX, sizeY;
    public final Vector3f scale = new Vector3f(1, 1, 1);
    public boolean explicit;
    public final Vector3f axisX = new Vector3f();
    public final Vector3f axisY = new Vector3f();
    /** Swap u0 and u1: Unity's stretched quad runs its texture from the head backwards. */
    public boolean flipU;

    private final Vector3f corner = new Vector3f();

    /** Valid until the next call. */
    public Vector3f corner(float cx, float cy) {
        if (explicit) {
            return corner.set(center).fma(cx, axisX).fma(cy, axisY);
        }
        return rotation.transform(corner.set(cx * sizeX, cy * sizeY, 0)).mul(scale).add(center);
    }

    public Vector3f normal(Vector3f dest) {
        if (explicit) {
            axisX.cross(axisY, dest);
            return dest.lengthSquared() > 1e-20f ? dest.normalize() : dest.set(0, 0, 1);
        }
        return rotation.transform(dest.set(0, 0, 1));
    }
}
