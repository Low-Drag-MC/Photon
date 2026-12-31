package com.lowdragmc.photon.client.collision;

import java.nio.ByteBuffer;
import org.joml.Vector3f;

/**
 * The surface of a solid that is no simple shape, in its own axes from the middle of its box. Compared by identity, and
 * any thread may read it.
 */
public sealed interface Surface permits HullSurface, FieldSurface {
    /** Where the middle of the box is, in the axes of what the solid belongs to. */
    Vector3f middle();

    /** Half the size of the box. */
    Vector3f half();

    /** Below zero inside. Outside it may say less than it is, but never more. */
    double distance(double x, double y, double z);

    /** Earliest contact of a sphere, as {@link BoxCast} has them. */
    boolean cast(double px, double py, double pz, double r, double dx, double dy, double dz, double tol, BoxCast.Hit out);

    /** How far a sphere has to go along the normal it is told to be clear of the solid; 0 when it is. */
    double separation(double px, double py, double pz, double r, double tol, BoxCast.Hit out);

    void closestPoint(double px, double py, double pz, double[] out);

    /** How much of a shader's buffer it takes; {@code vfx/BodyData} reads it there. */
    int bytes();

    void write(ByteBuffer data);
}
