package com.lowdragmc.photon.client.gameobject.emitter.data;

import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pure-math unit tests for {@link LimitVelocitySetting#applyLimit}.
 */
class LimitVelocityTest {

    @Test
    void scalarLimitWithFullDampenClampsMagnitudeAndPreservesDirection() {
        var vel = new Vector3f(6f, 8f, 0f); // speed = 10 blocks/s
        LimitVelocitySetting.applyLimit(vel, new Vector3f(), false, 5f,
                0f, 0f, 0f, 1f, 0f, false, false, 1f, 1f, 1f, 0.05f, null);
        assertEquals(3f, vel.x, 1e-4f);
        assertEquals(4f, vel.y, 1e-4f);
        assertEquals(0f, vel.z, 1e-4f);
        assertEquals(5f, vel.length(), 1e-4f);
    }

    @Test
    void scalarLimitWithPartialDampenDecaysExponentially() {
        var vel = new Vector3f(10f, 0f, 0f);
        float dtSec = 1f / 30f; // exactly one reference step: retained = (1 - 0.5)^1 = 0.5
        LimitVelocitySetting.applyLimit(vel, new Vector3f(), false, 4f,
                0f, 0f, 0f, 0.5f, 0f, false, false, 1f, 1f, 1f, dtSec, null);
        // 4 + (10 - 4) * 0.5 = 7.0
        assertEquals(7f, vel.x, 1e-4f);
    }

    @Test
    void velocityBelowLimitIsUntouchedWhenNoDrag() {
        var vel = new Vector3f(1f, 2f, -1f);
        LimitVelocitySetting.applyLimit(vel, new Vector3f(), false, 10f,
                0f, 0f, 0f, 1f, 0f, false, false, 1f, 1f, 1f, 0.05f, null);
        assertEquals(1f, vel.x, 1e-6f);
        assertEquals(2f, vel.y, 1e-6f);
        assertEquals(-1f, vel.z, 1e-6f);
    }

    @Test
    void separateAxesRespectsRotatedLimitSpace() {
        // Rotate limit space 90 deg around Y: sim +X maps to limit -Z, sim +Z maps to limit +X
        var toLimit = new Quaternionf().rotateY((float) (Math.PI / 2.0));
        // Velocity purely along sim +X (= limit -Z), magnitude 10
        var vel = new Vector3f(10f, 0f, 0f);
        // Limit X = 100, Y = 100, Z = 2 -> should clamp limit -Z to -2 -> back in sim space: (+2, 0, 0)
        LimitVelocitySetting.applyLimit(vel, new Vector3f(), true, 0f,
                100f, 100f, 2f, 1f, 0f, false, false, 1f, 1f, 1f, 0.05f, toLimit);
        assertEquals(2f, vel.x, 1e-4f);
        assertEquals(0f, vel.y, 1e-4f);
        assertEquals(0f, vel.z, 1e-4f);
    }

    @Test
    void aerodynamicDragScalesBySizeAndVelocitySquaredWithoutReversing() {
        // Base drag without size/velocity scaling: speed 10 - drag(2) * dt(0.5) = 9
        var vPlain = new Vector3f(10f, 0f, 0f);
        LimitVelocitySetting.applyLimit(vPlain, new Vector3f(), false, 100f,
                0f, 0f, 0f, 0f, 2f, false, false, 2f, 1f, 1f, 0.5f, null);
        assertEquals(9f, vPlain.x, 1e-4f);

        // Drag scaled by size (maxDim = 2 -> crossSection = pi/4 * 4 = pi): 10 - 2 * 0.5 * pi
        var vSize = new Vector3f(10f, 0f, 0f);
        LimitVelocitySetting.applyLimit(vSize, new Vector3f(), false, 100f,
                0f, 0f, 0f, 0f, 2f, false, true, 2f, 1f, 1f, 0.5f, null);
        assertEquals((float) (10.0 - Math.PI), vSize.x, 1e-4f);

        // Drag scaled by speed^2: 4 - 0.1 * 0.5 * 16 = 3.2
        var vVel = new Vector3f(4f, 0f, 0f);
        LimitVelocitySetting.applyLimit(vVel, new Vector3f(), false, 100f,
                0f, 0f, 0f, 0f, 0.1f, true, false, 1f, 1f, 1f, 0.5f, null);
        assertEquals(3.2f, vVel.x, 1e-4f);

        // Huge drag clamps cleanly to 0 without reversing sign
        var vHuge = new Vector3f(3f, 0f, 0f);
        LimitVelocitySetting.applyLimit(vHuge, new Vector3f(), false, 100f,
                0f, 0f, 0f, 0f, 1000f, true, true, 2f, 2f, 2f, 0.5f, null);
        assertEquals(0f, vHuge.length(), 1e-6f);
    }

    @Test
    void accountsForAnimatedVelocityOverLifetimeContribution() {
        // stored = (3, 0, 0), animated = (7, 0, 0) -> total = (10, 0, 0), clamped to 6 -> stored becomes -1 so stored + animated = 6
        var stored = new Vector3f(3f, 0f, 0f);
        var animated = new Vector3f(7f, 0f, 0f);
        LimitVelocitySetting.applyLimit(stored, animated, false, 6f,
                0f, 0f, 0f, 1f, 0f, false, false, 1f, 1f, 1f, 0.05f, null);
        assertEquals(-1f, stored.x, 1e-4f);
        assertEquals(6f, stored.x + animated.x, 1e-4f);
    }
}
