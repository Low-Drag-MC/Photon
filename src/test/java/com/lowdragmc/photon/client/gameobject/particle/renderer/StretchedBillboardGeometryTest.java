package com.lowdragmc.photon.client.gameobject.particle.renderer;

import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Expected values are worked by hand from QX's StretchedBillboardRenderer (classic and freeform). */
class StretchedBillboardGeometryTest {
    private static final Vector3fc FORWARD = new Vector3f(0, 0, -1);
    private static final Vector3fc UP = new Vector3f(0, 1, 0);
    private static final Vector3fc ONE = new Vector3f(1, 1, 1);
    private static final Vector3fc NO_PIVOT = new Vector3f();
    private static final float EPS = 1e-4f;

    private static BillboardQuad stretch(Vector3fc p, Vector3fc velocity, float ux, float uy, float lengthScale,
                                         float velocityScale, float m00, boolean ortho, float max,
                                         boolean freeform, boolean rotate, Vector3fc pivot) {
        return stretch(p, velocity, ux, uy, ONE, lengthScale, velocityScale, m00, ortho, max, freeform, rotate, pivot);
    }

    private static BillboardQuad stretch(Vector3fc p, Vector3fc velocity, float ux, float uy, Vector3fc scale,
                                         float lengthScale, float velocityScale, float m00, boolean ortho, float max,
                                         boolean freeform, boolean rotate, Vector3fc pivot) {
        var q = new BillboardQuad();
        q.center.set(p);
        StretchedBillboardGeometry.unity(q, p, FORWARD, UP, m00, ortho, velocity, ux, uy, scale, 0, lengthScale,
                velocityScale, max, freeform, rotate, pivot);
        return q;
    }

    private static void assertVec(float x, float y, float z, Vector3fc v) {
        assertEquals(x, v.x(), EPS, () -> "x of " + v);
        assertEquals(y, v.y(), EPS, () -> "y of " + v);
        assertEquals(z, v.z(), EPS, () -> "z of " + v);
    }

    @Test
    void classicPutsTheParticleAtTheHeadAndRunsTheLengthAlongTheVelocity() {
        var q = stretch(new Vector3f(0, 0, -10), new Vector3f(20, 0, 0), 1, 1, 2, 0, 1, false, 0,
                false, false, NO_PIVOT);
        assertTrue(q.explicit);
        assertTrue(q.flipU);
        assertVec(-1, 0, -10, q.center);
        assertVec(1, 0, 0, q.axisX);
        assertVec(0, 0.5f, 0, q.axisY);
        // the head corner sits on the particle
        assertVec(0, 0, -10, q.corner(1, 0));
    }

    @Test
    void classicLengthAddsSpeedTimesVelocityScale() {
        var q = stretch(new Vector3f(0, 0, -10), new Vector3f(20, 0, 0), 1, 1, 0, 0.1f, 1, false, 0,
                false, false, NO_PIVOT);
        assertVec(1, 0, 0, q.axisX);
        assertVec(-1, 0, -10, q.center);
    }

    @Test
    void pivotYMovesTheQuadAlongTheVelocityByTheUnstretchedSize() {
        var q = stretch(new Vector3f(0, 0, -10), new Vector3f(20, 0, 0), 1, 1, 2, 0, 1, false, 0,
                false, false, new Vector3f(0, 0.5f, 0));
        assertVec(0, 0, -10, q.center);
    }

    @Test
    void maxParticleSizeCapsOnlyTheWidthByTheViewportAtTheParticlesDepth() {
        // perspective: viewport width at depth 10 with m00 = 1 is 20 blocks; 1 % of it is 0.2
        var q = stretch(new Vector3f(0, 0, -10), new Vector3f(20, 0, 0), 1, 1, 2, 0, 1, false, 0.01f,
                false, false, NO_PIVOT);
        assertVec(1, 0, 0, q.axisX);
        assertVec(0, 0.1f, 0, q.axisY);

        // twice as far, twice the cap
        var far = stretch(new Vector3f(0, 0, -20), new Vector3f(20, 0, 0), 1, 1, 2, 0, 1, false, 0.01f,
                false, false, NO_PIVOT);
        assertVec(0, 0.2f, 0, far.axisY);

        // orthographic: the depth drops out, the viewport is 2 / m00
        var ortho = stretch(new Vector3f(0, 0, -20), new Vector3f(20, 0, 0), 1, 1, 2, 0, 0.1f, true, 0.01f,
                false, false, NO_PIVOT);
        assertVec(0, 0.1f, 0, ortho.axisY);

        // a cap wider than the particle changes nothing; 0 means no limit
        var loose = stretch(new Vector3f(0, 0, -10), new Vector3f(20, 0, 0), 1, 1, 2, 0, 1, false, 0.5f,
                false, false, NO_PIVOT);
        assertVec(0, 0.5f, 0, loose.axisY);
    }

    @Test
    void aParticleAtRestDrawsNothing() {
        var q = stretch(new Vector3f(0, 0, -10), new Vector3f(), 1, 1, 2, 0, 1, false, 0,
                false, false, new Vector3f(0.3f, 0.5f, 0));
        assertVec(0, 0, 0, q.axisX);
        assertVec(0, 0, 0, q.axisY);
        assertVec(0, 0, -10, q.center);
    }

    @Test
    void classicWidthIsScreenPerpendicularToTheMotionInAnyDirection() {
        var p = new Vector3f(3, -2, -10);
        var velocity = new Vector3f(5, 7, -3);
        var q = stretch(p, velocity, 0.6f, 1.5f, 1, 0.05f, 1, false, 0, false, false, NO_PIVOT);
        var d = new Vector3f(velocity).normalize();
        float length = 1.5f + velocity.length() * 0.05f;
        // length runs along the velocity, the head on the particle
        assertVec(d.x * length / 2, d.y * length / 2, d.z * length / 2, q.axisX);
        assertVec(p.x, p.y, p.z, q.corner(1, 0));
        // the width lies in the screen plane, 0.6 wide
        assertEquals(0, q.axisY.dot(FORWARD), EPS);
        assertEquals(0.3f, q.axisY.length(), EPS);
        // and across the motion as the eye sees it: d * depth - p * (d . forward)
        float depth = FORWARD.dot(p);
        var screenMotion = new Vector3f(d).mul(depth).sub(new Vector3f(p).mul(d.dot(FORWARD)));
        assertEquals(0, q.axisY.dot(screenMotion), EPS);
    }

    @Test
    void freeformDeformsTheCameraFacingQuadAlongTheVelocity() {
        // U = (1, 0.5) and length 1: the quad is stretched by |L / U.y| = 2 along the velocity
        var q = stretch(new Vector3f(0, 0, -10), new Vector3f(0, 20, 0), 1, 0.5f, 2, 0, 1, false, 0,
                true, false, NO_PIVOT);
        assertTrue(q.explicit);
        assertVec(0.5f, 0, 0, q.axisX);
        assertVec(0, 0.5f, 0, q.axisY);
        assertVec(0, 0, -10, q.center);
    }

    @Test
    void freeformRotateWithStretchTurnsTheQuadOntoTheVelocity() {
        var q = stretch(new Vector3f(0, 0, -10), new Vector3f(0, 20, 0), 1, 0.5f, 2, 0, 1, false, 0,
                true, true, NO_PIVOT);
        assertVec(0, 1, 0, q.axisX);
        assertVec(-0.25f, 0, 0, q.axisY);
    }

    @Test
    void freeformMaxParticleSizeScalesTheWholeQuad() {
        var q = stretch(new Vector3f(0, 0, -10), new Vector3f(0, 20, 0), 1, 0.5f, 2, 0, 1, false, 0.025f,
                true, false, NO_PIVOT);
        // viewport 20, cap 0.5 = half of U.x
        assertVec(0.25f, 0, 0, q.axisX);
        assertVec(0, 0.25f, 0, q.axisY);
    }

    @Test
    void maxParticleSizeMeasuresTheWidthAfterTheSpaceScale() {
        var scaled = new Vector3f(4, 4, 4);
        // U.x 0.5 drawn 2 wide under a x4 space; the cap at depth 10 is 1 % of 20 = 0.2
        var classic = stretch(new Vector3f(0, 0, -10), new Vector3f(20, 0, 0), 0.5f, 0.5f, scaled, 1, 0, 1, false,
                0.01f, false, false, NO_PIVOT);
        assertEquals(0.2f, 2 * classic.axisY.length(), EPS, "classic");
        var uncapped = stretch(new Vector3f(0, 0, -10), new Vector3f(20, 0, 0), 0.5f, 0.5f, scaled, 1, 0, 1, false,
                0f, false, false, NO_PIVOT);
        assertEquals(2f, 2 * uncapped.axisY.length(), EPS, "no cap: U.x times the scale");

        var freeform = stretch(new Vector3f(0, 0, -10), new Vector3f(0, 20, 0), 0.5f, 0.5f, scaled, 2, 0, 1, false,
                0.01f, true, false, NO_PIVOT);
        assertEquals(0.2f, 2 * freeform.axisX.length(), EPS, "freeform");
    }

    @Test
    void orthographicClassicWidthIsAcrossTheMotionOnScreenWherever() {
        // off axis, moving partly into the screen: under a perspective the width tilts with the view ray
        var p = new Vector3f(5, 3, -10);
        var velocity = new Vector3f(20, 0, 20);
        var ortho = stretch(p, velocity, 1, 1, 1, 0, 0.1f, true, 0, false, false, NO_PIVOT);
        assertEquals(0.5f, ortho.axisY.length(), EPS);
        assertEquals(0, ortho.axisY.dot(FORWARD), EPS, "in the screen plane");
        assertEquals(0, ortho.axisY.dot(new Vector3f(velocity).normalize()), EPS, "across the motion");
        assertEquals(0, ortho.axisY.x(), EPS, "straight up the screen, as on the view axis");

        var perspective = stretch(p, velocity, 1, 1, 1, 0, 1, false, 0, false, false, NO_PIVOT);
        assertTrue(Math.abs(perspective.axisY.x()) > 1e-2f, "perspective tilts it: " + perspective.axisY);
    }

    @Test
    void orthographicFreeformFacesAlongTheViewWherever() {
        var p = new Vector3f(5, 3, -10);
        var ortho = stretch(p, new Vector3f(0, 20, 0), 1, 0.5f, 2, 0, 0.1f, true, 0, true, false, NO_PIVOT);
        assertEquals(0, ortho.axisX.dot(FORWARD), EPS);
        assertEquals(0, ortho.axisY.dot(FORWARD), EPS);
        var perspective = stretch(p, new Vector3f(0, 20, 0), 1, 0.5f, 2, 0, 1, false, 0, true, false, NO_PIVOT);
        assertTrue(Math.abs(perspective.axisX.dot(FORWARD)) > 1e-2f, "perspective faces the eye: " + perspective.axisX);
    }

    @Test
    void cameraMotionMeasuresTheFrameToFrameDeltaInBlocksPerSecond() {
        var sample = new CameraMotion.Sample();
        assertEquals(0, sample.advance(1, 0, new Vec3(5, 64, 5)).length(), "no previous frame");
        assertEquals(0, sample.advance(2, 50_000_000L, new Vec3(5, 64, 5)).length(), "a standing camera");
        var moving = sample.advance(3, 100_000_000L, new Vec3(6, 64, 5));
        assertVec(20, 0, 0, moving);
        // asked again within the same frame: the same answer, not a zero delta
        assertVec(20, 0, 0, sample.advance(3, 120_000_000L, new Vec3(6, 64, 5)));
    }

    @Test
    void billboardQuadCorners() {
        var q = new BillboardQuad();
        q.center.set(1, 2, 3);
        q.sizeX = 2;
        q.sizeY = 1;
        q.rotation.identity();
        assertVec(3, 3, 3, q.corner(1, 1));
        assertVec(0, 0, 1, q.normal(new Vector3f()));

        q.rotation.set(new Quaternionf().rotateZ((float) Math.PI / 2));
        q.scale.set(1, 3, 1);
        // rotated first, then the space scale in world axes
        assertVec(1, 8, 3, q.corner(1, 0));

        q.explicit = true;
        q.axisX.set(0, 0, 2);
        q.axisY.set(0, 1, 0);
        assertVec(1, 1, 5, q.corner(1, -1));
        assertVec(-1, 0, 0, q.normal(new Vector3f()));
    }
}
