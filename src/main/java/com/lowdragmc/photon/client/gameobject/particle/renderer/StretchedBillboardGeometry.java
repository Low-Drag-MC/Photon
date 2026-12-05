package com.lowdragmc.photon.client.gameobject.particle.renderer;

import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * Unity's velocity-stretched billboard, classic and freeform. Sizes are Unity's (a Photon size doubled),
 * the velocity is in blocks/second, and {@code p} is the particle relative to the eye. The quad is a
 * parallelogram in general, so it comes out as two half axes.
 */
public final class StretchedBillboardGeometry {
    private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

    private StretchedBillboardGeometry() {
    }

    /**
     * @param m00           the projection's horizontal scale, for Max Particle Size
     * @param maxParticleSize a fraction of the viewport width; 0 or less = no limit
     */
    public static void unity(BillboardQuad out, Vector3fc p, Vector3fc forward, Vector3fc up, float m00,
                             boolean orthographic, Vector3fc velocity, float ux, float uy, Vector3fc scale,
                             float roll, float lengthScale, float velocityScale, float maxParticleSize,
                             boolean freeform, boolean rotateWithStretch, Vector3fc pivot) {
        out.explicit = true;
        out.flipU = true;
        out.axisX.zero();
        out.axisY.zero();
        var w = SCRATCH.get();
        var offset = w.offset.zero();
        float speed = velocity.length();
        // a particle at rest has no direction to stretch along: Unity draws nothing
        if (speed > 0 && Float.isFinite(speed)) {
            var d = w.d.set(velocity).div(speed);
            float depth = forward.dot(p);
            float viewportWidth = Math.abs(m00) > 0
                    ? 2 * (orthographic ? 1 : Math.abs(depth)) / Math.abs(m00) : Float.MAX_VALUE;
            float cap = maxParticleSize > 0 ? viewportWidth * maxParticleSize : Float.POSITIVE_INFINITY;
            float scaledY = uy * Math.abs(scale.x());
            float length = Math.fma(scaledY, lengthScale, speed * velocityScale);
            // an orthographic eye looks along forward everywhere, not along p
            var view = orthographic ? forward : p;
            if (Float.isFinite(length)) {
                if (freeform) {
                    freeform(w, out, view, forward, up, d, ux, uy, scale, cap, length, roll, rotateWithStretch, pivot);
                } else if (length != 0) {
                    classic(w, out, view, forward, up, d, scale, ux, cap, scaledY, orthographic ? 1 : depth,
                            length, pivot);
                } else {
                    offset.set(d).mul(2 * scaledY * pivot.y());
                }
            }
        }
        out.center.add(offset);
    }

    /** The quad is built around the velocity: its length runs along it, its width faces the eye. */
    private static void classic(Scratch w, BillboardQuad out, Vector3fc p, Vector3fc forward, Vector3fc up,
                                Vector3fc d, Vector3fc scale, float ux, float cap, float scaledY, float depth,
                                float length, Vector3fc pivot) {
        var side = w.side.set(d).mul(depth).fma(-d.dot(forward), p);
        forward.cross(side, side);
        if (side.lengthSquared() > 0) side.normalize();
        var right = w.right.set(up).cross(forward);
        float horizontal = side.dot(right) * scale.x();
        float vertical = side.dot(up) * scale.y();
        float sideScale = (float) Math.sqrt(horizontal * horizontal + vertical * vertical);
        float width = sideScale > 0 ? Math.min(Math.abs(ux), cap / sideScale) : Math.abs(ux);
        side.set(right).mul(horizontal).fma(vertical, up).mul(Math.copySign(width, length));
        // the particle sits at the head; pivot.y moves it along the velocity by the unstretched size
        w.offset.set(d).mul(-0.5f * length + 2 * scaledY * pivot.y()).fma(-pivot.x(), side);
        out.axisX.set(d).mul(0.5f * length);
        out.axisY.set(side).mul(-0.5f);
    }

    /** The camera-facing quad, deformed along the velocity, so it keeps its width when coming at the eye. */
    private static void freeform(Scratch w, BillboardQuad out, Vector3fc p, Vector3fc forward, Vector3fc up,
                                 Vector3fc d, float ux, float uy, Vector3fc scale, float cap, float length,
                                 float roll, boolean rotateWithStretch, Vector3fc pivot) {
        var n = w.n.set(p);
        if (n.lengthSquared() > 0) n.normalize();
        else n.set(forward);
        var facingU = w.right.set(up).cross(n);
        if (facingU.lengthSquared() > 0) facingU.normalize();
        var facingV = w.facingV.set(facingU).cross(n);
        var u = w.u;
        if (rotateWithStretch) {
            float x = d.dot(facingU);
            float y = -d.dot(facingV);
            if (x == 0) {
                u.set(facingV);
            } else {
                // Unity scales the sine by scale.y and recovers the cosine's sign from the quadrant
                float planar = (float) Math.sqrt(x * x + y * y);
                float sine = Math.max(-1f, Math.min(1f, scale.y() * y / planar));
                float cosine = Math.copySign((float) Math.sqrt(1 - sine * sine), x);
                u.set(facingU).mul(-cosine).fma(sine, facingV);
            }
        } else {
            u.set(facingU);
        }
        var v = w.v.set(u).cross(n);
        float cosine = (float) Math.cos(roll);
        float sine = (float) Math.sin(roll);
        float deform = (uy == 0 ? 0 : Math.abs(length / uy)) - 1;

        var axisX = out.axisX.set(u).mul(cosine).fma(sine, v).mul(ux);
        var axisY = out.axisY.set(v).mul(cosine).fma(-sine, u).mul(uy);
        if (scale.x() != 1 || scale.y() != 1) {
            scalePlane(axisX, facingU, facingV, scale);
            scalePlane(axisY, facingU, facingV, scale);
        }
        float width = axisX.length();
        float ratio = width > cap ? cap / width : 1;
        axisX.fma(deform * axisX.dot(d), d);
        axisY.fma(deform * axisY.dot(d), d);
        w.offset.set(n).fma(deform * n.dot(d), d).mul(pivot.z() * ux * scale.x())
                .fma(pivot.x(), axisX).fma(-pivot.y(), axisY);
        axisX.mul(-0.5f * ratio);
        axisY.mul(-0.5f * ratio);
    }

    private static void scalePlane(Vector3f axis, Vector3fc u, Vector3fc v, Vector3fc scale) {
        float x = axis.dot(u) * scale.x();
        float y = axis.dot(v) * scale.y();
        axis.set(u).mul(x).fma(y, v);
    }

    private static final class Scratch {
        private final Vector3f offset = new Vector3f();
        private final Vector3f d = new Vector3f();
        private final Vector3f side = new Vector3f();
        private final Vector3f right = new Vector3f();
        private final Vector3f facingV = new Vector3f();
        private final Vector3f n = new Vector3f();
        private final Vector3f u = new Vector3f();
        private final Vector3f v = new Vector3f();
    }
}
