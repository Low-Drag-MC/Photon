package com.lowdragmc.photon.client.collision;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Geometric unit tests for {@link ColliderTarget.Shape#CAPSULE}, {@link BoxCast#sphereVsCapsule},
 * and {@link ColliderTarget#intersectsSweep} across all four shapes.
 */
class CapsuleColliderTest {

    @Test
    void sphereVsCapsuleHitsCylinderBodyAndEndCapsWithExactTimeAndNormal() {
        var hit = new BoxCast.Hit();
        // Vertical Y capsule centered at origin: halfLength = 2 (segment y in [-2, 2]), capRadius = 1
        // 1. Horizontal cast hitting cylinder body from x = 5 moving -5 in X with sphere r = 0.5 -> reach = 1.5
        //    Contact at x = 1.5 -> distance = 3.5 -> t = 3.5 / 5 = 0.7, normal = (+1, 0, 0)
        assertTrue(BoxCast.sphereVsCapsule(5, 0.5, 0, 0.5, -5, 0, 0,
                0, 0, 0, 0, 1, 0, 2, 1, 1e-6, hit));
        assertEquals(0.7, hit.t, 1e-5);
        assertEquals(1.0, hit.nx, 1e-5);
        assertEquals(0.0, hit.ny, 1e-5);
        assertEquals(0.0, hit.nz, 1e-5);

        // 2. Vertical cast hitting top hemispherical cap from y = 6 moving -5 in Y with r = 0.5
        //    Top cap center is (0, 2, 0), reach = 1.5 -> contact at y = 3.5 -> distance = 2.5 -> t = 0.5, normal = (0, 1, 0)
        assertTrue(BoxCast.sphereVsCapsule(0, 6, 0, 0.5, 0, -5, 0,
                0, 0, 0, 0, 1, 0, 2, 1, 1e-6, hit));
        assertEquals(0.5, hit.t, 1e-5);
        assertEquals(0.0, hit.nx, 1e-5);
        assertEquals(1.0, hit.ny, 1e-5);
        assertEquals(0.0, hit.nz, 1e-5);

        // 3. Miss passing beside capsule (z = 2.0 > reach 1.5)
        assertFalse(BoxCast.sphereVsCapsule(5, 0, 2.0, 0.5, -10, 0, 0,
                0, 0, 0, 0, 1, 0, 2, 1, 1e-6, hit));
    }

    @Test
    void capsuleTargetContainsSeparationAndClosestPoint() {
        var cap = ColliderTarget.capsule(1L, null, false, 0, 0, 0, 0, 1, 0, 2.0, 1.0);
        // Inside cylinder
        assertTrue(cap.contains(0.5, 1.0, 0, 0));
        // Inside top hemisphere (cap center at y=2, point at y=2.8 -> dist 0.8 < 1.0)
        assertTrue(cap.contains(0, 2.8, 0, 0));
        // Outside top hemisphere (point at y=3.2 -> dist 1.2 > 1.0)
        assertFalse(cap.contains(0, 3.2, 0, 0));
        // Just inside when particle radius = 0.3 (1.2 < 1.3)
        assertTrue(cap.contains(0, 3.2, 0, 0.3));

        // Separation on cylinder side
        var hit = new BoxCast.Hit();
        double sep = cap.separation(0.6, 1.0, 0, 0.5, 1e-6, hit);
        // dist = 0.6, reach = 1.5 -> depth = 0.9, normal = (+1, 0, 0)
        assertEquals(0.9, sep, 1e-5);
        assertEquals(1.0, hit.nx, 1e-5);
        assertEquals(0.0, hit.ny, 1e-5);

        // Separation directly on spine produces valid unit perpendicular normal
        double spineSep = cap.separation(0, 0.5, 0, 0.25, 1e-6, hit);
        assertEquals(1.25, spineSep, 1e-5);
        assertEquals(1.0, Math.sqrt(hit.nx * hit.nx + hit.ny * hit.ny + hit.nz * hit.nz), 1e-5);

        // Closest point on cap surface
        double[] closest = new double[3];
        cap.closestPoint(0, 5.0, 0, closest);
        assertEquals(0.0, closest[0], 1e-5);
        assertEquals(3.0, closest[1], 1e-5);
        assertEquals(0.0, closest[2], 1e-5);
    }

    @Test
    void intersectsSweepDetectsFastPassThroughAndExactRoundedBoxCorners() {
        // Thin vertical capsule at origin (r=0.5, halfLen=1): fast segment passing completely through in 1 step
        var cap = ColliderTarget.capsule(1L, null, true, 0, 0, 0, 0, 1, 0, 1.0, 0.5);
        assertTrue(cap.intersectsSweep(-10, 0, 0, 10, 0, 0, 0.1));
        assertFalse(cap.intersectsSweep(-10, 3, 0, 10, 3, 0, 0.1));

        // Plane at y=0 facing +Y: sweep crossing below y=0 intersects; staying above y=1 does not
        var plane = ColliderTarget.plane(2L, null, true, 0, 0, 0, 0, 1, 0);
        assertTrue(plane.intersectsSweep(0, 2, 0, 0, -2, 0, 0));
        assertFalse(plane.intersectsSweep(0, 2, 0, 0, 1, 0, 0.5));

        // Unit box [-1, 1]^3 with sphere radius r = 1.0:
        // Point (1.8, 1.8, 0) is inside the inflated AABB [-2, 2]^3, but its Euclidean distance to corner (1, 1, 0)
        // is sqrt(0.8^2 + 0.8^2) = 1.131 > 1.0 -> MUST NOT intersect the exact rounded box!
        var box = ColliderTarget.box(3L, null, true, 0, 0, 0,
                new double[]{1, 0, 0, 0, 1, 0, 0, 0, 1}, 1, 1, 1);
        assertNotNull(box);
        assertFalse(box.intersectsSweep(1.8, 1.8, 0, 1.8, 1.8, 0, 1.0),
                "corner outside rounded radius must not false-positive");
        // Point (1.6, 1.6, 0) -> dist to corner (1, 1, 0) = sqrt(0.72) = 0.848 < 1.0 -> MUST intersect!
        assertTrue(box.intersectsSweep(1.6, 1.6, 0, 1.6, 1.6, 0, 1.0));
        // Fast segment slicing cleanly through box
        assertTrue(box.intersectsSweep(-5, 0, 0, 5, 0, 0, 0.0));
    }
}
