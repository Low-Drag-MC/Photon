package com.lowdragmc.photon.client.gameobject.emitter.data;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Correctness, divergence-free verification, octave/damping behavior, and speed sanity tests for {@link CurlNoise3D}.
 */
class CurlNoise3DTest {

    @Test
    void curl3DIsDivergenceFreeAcrossSpace() {
        var rng = new Random(42L);
        double eps = 1e-4;
        var xp = new Vector3f();
        var xm = new Vector3f();
        var yp = new Vector3f();
        var ym = new Vector3f();
        var zp = new Vector3f();
        var zm = new Vector3f();

        double maxAbsDiv = 0.0;
        for (int i = 0; i < 100; i++) {
            double x = (rng.nextDouble() - 0.5) * 40.0;
            double y = (rng.nextDouble() - 0.5) * 40.0;
            double z = (rng.nextDouble() - 0.5) * 40.0;

            CurlNoise3D.sample3DOctave(x + eps, y, z, xp);
            CurlNoise3D.sample3DOctave(x - eps, y, z, xm);
            CurlNoise3D.sample3DOctave(x, y + eps, z, yp);
            CurlNoise3D.sample3DOctave(x, y - eps, z, ym);
            CurlNoise3D.sample3DOctave(x, y, z + eps, zp);
            CurlNoise3D.sample3DOctave(x, y, z - eps, zm);

            double dvxDx = (xp.x - xm.x) / (2.0 * eps);
            double dvyDy = (yp.y - ym.y) / (2.0 * eps);
            double dvzDz = (zp.z - zm.z) / (2.0 * eps);
            double div = Math.abs(dvxDx + dvyDy + dvzDz);
            maxAbsDiv = Math.max(maxAbsDiv, div);
        }
        assertTrue(maxAbsDiv < 5e-3, "3D analytical curl must be divergence-free, max |div| = " + maxAbsDiv);
    }

    @Test
    void spatialCoherenceAndNonZeroOriginAcrossAllQualities() {
        for (var q : NoiseSetting.Quality.values()) {
            var atOrigin = CurlNoise3D.sample(q, 0.0, 0.0, 0.0, 1f, 1, 0.5f, 2f, true, new Vector3f());
            assertTrue(atOrigin.isFinite(), q + " at origin must be finite");
            assertTrue(atOrigin.length() > 1e-4f, q + " at origin should be non-zero, got " + atOrigin);

            var nearA = CurlNoise3D.sample(q, 3.1, -2.4, 1.7, 1f, 2, 0.5f, 2f, true, new Vector3f());
            var nearB = CurlNoise3D.sample(q, 3.11, -2.39, 1.71, 1f, 2, 0.5f, 2f, true, new Vector3f());
            var farC = CurlNoise3D.sample(q, 18.7, 11.2, -9.5, 1f, 2, 0.5f, 2f, true, new Vector3f());
            assertTrue(nearA.distance(nearB) < 0.1f, q + " nearby points must be spatially coherent");
            assertTrue(nearA.distance(farC) > nearA.distance(nearB), q + " distant points should differ more than nearby points");
        }
    }

    @Test
    void dampingToggleScalesOutputByFrequencyWhenDisabled() {
        var damped = CurlNoise3D.sample(NoiseSetting.Quality.Noise3D, 1.3, -0.7, 2.1,
                4.0f, 2, 0.5f, 2.0f, true, new Vector3f());
        var undamped = CurlNoise3D.sample(NoiseSetting.Quality.Noise3D, 1.3, -0.7, 2.1,
                4.0f, 2, 0.5f, 2.0f, false, new Vector3f());
        assertEquals(damped.x * 4.0f, undamped.x, 1e-5f);
        assertEquals(damped.y * 4.0f, undamped.y, 1e-5f);
        assertEquals(damped.z * 4.0f, undamped.z, 1e-5f);
    }

    @Test
    void multiOctaveSamplingIsBoundedAndFast() {
        var out = new Vector3f();
        float maxComponent = 0f;
        long t0 = System.nanoTime();
        for (int i = 0; i < 50_000; i++) {
            CurlNoise3D.sample(NoiseSetting.Quality.Noise3D, i * 0.013, i * 0.017, i * 0.011,
                    1.5f, 2, 0.5f, 2.0f, true, out);
            assertTrue(out.isFinite());
            maxComponent = Math.max(maxComponent, Math.max(Math.abs(out.x), Math.max(Math.abs(out.y), Math.abs(out.z))));
        }
        long elapsedMs = (System.nanoTime() - t0) / 1_000_000L;
        assertTrue(maxComponent > 0.1f && maxComponent < 3.0f, "normalized curl range sanity: max=" + maxComponent);
        assertTrue(elapsedMs < 2000L, "50k 2-octave 3D curl samples should run well under 2s, took " + elapsedMs + "ms");
    }

    @Test
    void handlesExtremeCoordinatesAndNonFiniteInputsSafely() {
        var out = new Vector3f();
        for (var q : NoiseSetting.Quality.values()) {
            CurlNoise3D.sample(q, 1_000_000.3, -1_000_000.7, 5_000_000.1,
                    100f, 4, 0.5f, 4.0f, true, out);
            assertTrue(out.isFinite(), q + " must stay finite at extreme world coords * high freq: " + out);
            assertTrue(out.length() < 5f, q + " amplitude must remain bounded at extreme coords: " + out);

            CurlNoise3D.sample(q, Double.NaN, 0.0, 0.0, 1f, 1, 0.5f, 2f, true, out);
            assertEquals(new Vector3f(0f, 0f, 0f), out);
            CurlNoise3D.sample(q, 0.0, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 1f, 1, 0.5f, 2f, true, out);
            assertEquals(new Vector3f(0f, 0f, 0f), out);
        }
    }
}
