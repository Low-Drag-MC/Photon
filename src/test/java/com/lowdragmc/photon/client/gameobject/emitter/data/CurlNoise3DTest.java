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
    void everyQualityIsDivergenceFreeAcrossSpace() {
        var rng = new Random(42L);
        double eps = 1e-4;
        var p = new Vector3f();
        var m = new Vector3f();
        for (var q : NoiseSetting.Quality.values()) {
            double maxAbsDiv = 0.0;
            for (int i = 0; i < 100; i++) {
                double x = (rng.nextDouble() - 0.5) * 40.0;
                double y = (rng.nextDouble() - 0.5) * 40.0;
                double z = (rng.nextDouble() - 0.5) * 40.0;
                CurlNoise3D.sample(q, x + eps, y, z, 1.3f, 2, 0.5f, 2f, p);
                CurlNoise3D.sample(q, x - eps, y, z, 1.3f, 2, 0.5f, 2f, m);
                double div = (p.x - m.x) / (2.0 * eps);
                CurlNoise3D.sample(q, x, y + eps, z, 1.3f, 2, 0.5f, 2f, p);
                CurlNoise3D.sample(q, x, y - eps, z, 1.3f, 2, 0.5f, 2f, m);
                div += (p.y - m.y) / (2.0 * eps);
                CurlNoise3D.sample(q, x, y, z + eps, 1.3f, 2, 0.5f, 2f, p);
                CurlNoise3D.sample(q, x, y, z - eps, 1.3f, 2, 0.5f, 2f, m);
                div += (p.z - m.z) / (2.0 * eps);
                maxAbsDiv = Math.max(maxAbsDiv, Math.abs(div));
            }
            assertTrue(maxAbsDiv < 5e-3, q + " curl must be divergence-free, max |div| = " + maxAbsDiv);
        }
    }

    /**
     * Unity's lower qualities drop noise dimensions per potential, not field axes: the field still changes along
     * every axis. The 1D field's x follows z, its y follows x and its z follows y.
     */
    @Test
    void lowerQualitiesStillVaryAlongEveryAxis() {
        var base = new Vector3f();
        var moved = new Vector3f();
        double[][] steps = {{0.37, 0, 0}, {0, 0.37, 0}, {0, 0, 0.37}};
        for (var q : NoiseSetting.Quality.values()) {
            for (var step : steps) {
                float largest = 0f;
                for (int i = 0; i < 50; i++) {
                    double x = i * 0.71, y = i * -0.53, z = i * 0.29;
                    CurlNoise3D.sample(q, x, y, z, 1f, 1, 0.5f, 2f, base);
                    CurlNoise3D.sample(q, x + step[0], y + step[1], z + step[2], 1f, 1, 0.5f, 2f, moved);
                    largest = Math.max(largest, base.distance(moved));
                }
                assertTrue(largest > 0.05f, q + " must change along " + java.util.Arrays.toString(step));
            }
        }

        // 1D: each axis of the field depends on exactly one coordinate
        CurlNoise3D.sample1DOctave(0.3, 0.6, 0.9, base);
        CurlNoise3D.sample1DOctave(5.3, 0.6, 0.9, moved);
        assertEquals(base.x, moved.x, 0f, "1D x does not follow x");
        assertEquals(base.z, moved.z, 0f, "1D z does not follow x");
        CurlNoise3D.sample1DOctave(0.3, 4.1, 0.9, moved);
        assertEquals(base.x, moved.x, 0f, "1D x does not follow y");
        assertEquals(base.y, moved.y, 0f, "1D y does not follow y");
        CurlNoise3D.sample1DOctave(0.3, 0.6, 7.7, moved);
        assertEquals(base.y, moved.y, 0f, "1D y does not follow z");
        assertEquals(base.z, moved.z, 0f, "1D z does not follow z");
    }

    /** The cheaper kernels are the 3D one with coordinates dropped, so the qualities share one hash and amplitude. */
    @Test
    void lowerDimensionKernelsAreThe3DNoiseOnALineAndAPlane() {
        double[] g = new double[4];
        double[] g3 = new double[4];
        var rng = new Random(7L);
        for (int i = 0; i < 200; i++) {
            double x = (rng.nextDouble() - 0.5) * 600.0;
            double y = (rng.nextDouble() - 0.5) * 600.0;
            CurlNoise3D.evalGrad1D(x, g);
            CurlNoise3D.evalGrad3D(x, 0, 0, g3);
            assertEquals(g3[3], g[3], 1e-12);
            assertEquals(g3[0], g[0], 1e-12);
            CurlNoise3D.evalGrad2D(x, y, g);
            CurlNoise3D.evalGrad3D(x, y, 0, g3);
            assertEquals(g3[3], g[3], 1e-12);
            assertEquals(g3[0], g[0], 1e-12);
            assertEquals(g3[1], g[1], 1e-12);
        }
    }

    @Test
    void analyticGradientsMatchFiniteDifferences() {
        double eps = 1e-6;
        double[] g = new double[4];
        double[] p = new double[4];
        double[] m = new double[4];
        for (int i = 0; i < 100; i++) {
            double x = i * 0.137 - 6.1, y = i * -0.291 + 3.3, z = i * 0.071;
            CurlNoise3D.evalGrad3D(x, y, z, g);
            CurlNoise3D.evalGrad3D(x + eps, y, z, p);
            CurlNoise3D.evalGrad3D(x - eps, y, z, m);
            assertEquals((p[3] - m[3]) / (2 * eps), g[0], 1e-5);
            CurlNoise3D.evalGrad3D(x, y + eps, z, p);
            CurlNoise3D.evalGrad3D(x, y - eps, z, m);
            assertEquals((p[3] - m[3]) / (2 * eps), g[1], 1e-5);
            CurlNoise3D.evalGrad3D(x, y, z + eps, p);
            CurlNoise3D.evalGrad3D(x, y, z - eps, m);
            assertEquals((p[3] - m[3]) / (2 * eps), g[2], 1e-5);
            CurlNoise3D.evalGrad1D(x, g);
            CurlNoise3D.evalGrad1D(x + eps, p);
            CurlNoise3D.evalGrad1D(x - eps, m);
            assertEquals((p[3] - m[3]) / (2 * eps), g[0], 1e-5);
        }
    }

    @Test
    void spatialCoherenceAndNonZeroOriginAcrossAllQualities() {
        for (var q : NoiseSetting.Quality.values()) {
            var atOrigin = CurlNoise3D.sample(q, 0.0, 0.0, 0.0, 1f, 1, 0.5f, 2f, new Vector3f());
            assertTrue(atOrigin.isFinite(), q + " at origin must be finite");
            assertTrue(atOrigin.length() > 1e-4f, q + " at origin should be non-zero, got " + atOrigin);

            var nearA = CurlNoise3D.sample(q, 3.1, -2.4, 1.7, 1f, 2, 0.5f, 2f, new Vector3f());
            var nearB = CurlNoise3D.sample(q, 3.11, -2.39, 1.71, 1f, 2, 0.5f, 2f, new Vector3f());
            var farC = CurlNoise3D.sample(q, 18.7, 11.2, -9.5, 1f, 2, 0.5f, 2f, new Vector3f());
            assertTrue(nearA.distance(nearB) < 0.1f, q + " nearby points must be spatially coherent");
            assertTrue(nearA.distance(farC) > nearA.distance(nearB), q + " distant points should differ more than nearby points");
        }
    }

    /** Unity scales by the frequency only without damping; the signal itself is the same either way. */
    @Test
    void dampingIsAGainOfOneOrTheFrequency() {
        assertEquals(1f, CurlNoise3D.frequencyGain(true, 4f));
        assertEquals(4f, CurlNoise3D.frequencyGain(false, 4f));
        assertEquals(1e-4f, CurlNoise3D.frequencyGain(false, 0f), 1e-9f, "a zero frequency clamps like Unity's");
        assertEquals(2.5f, CurlNoise3D.frequencyGain(false, -2.5f));
    }

    /** Octaves average with their weights: one octave alone, or a zero multiplier, is the first octave as is. */
    @Test
    void octavesAreAWeightedAverage() {
        var single = CurlNoise3D.sample(NoiseSetting.Quality.Noise3D, 1.3, -0.7, 2.1, 2f, 1, 0.5f, 2f, new Vector3f());
        var octave = new Vector3f();
        CurlNoise3D.sample3DOctave(2.6, -1.4, 4.2, octave);
        assertEquals(octave.x, single.x, 1e-6f);
        assertEquals(octave.y, single.y, 1e-6f);
        assertEquals(octave.z, single.z, 1e-6f);

        var muted = CurlNoise3D.sample(NoiseSetting.Quality.Noise3D, 1.3, -0.7, 2.1, 2f, 4, 0f, 2f, new Vector3f());
        assertEquals(single, muted);

        var second = new Vector3f();
        CurlNoise3D.sample3DOctave(2.6 * 3, -1.4 * 3, 4.2 * 3, second);
        var two = CurlNoise3D.sample(NoiseSetting.Quality.Noise3D, 1.3, -0.7, 2.1, 2f, 2, 0.5f, 3f, new Vector3f());
        assertEquals((octave.x + 0.5f * second.x) / 1.5f, two.x, 1e-6f);
        assertEquals((octave.y + 0.5f * second.y) / 1.5f, two.y, 1e-6f);
        assertEquals((octave.z + 0.5f * second.z) / 1.5f, two.z, 1e-6f);
    }

    @Test
    void multiOctaveSamplingIsBoundedAndFast() {
        var out = new Vector3f();
        for (var q : NoiseSetting.Quality.values()) {
            float maxComponent = 0f;
            long t0 = System.nanoTime();
            for (int i = 0; i < 50_000; i++) {
                CurlNoise3D.sample(q, i * 0.013, i * 0.017, i * 0.011, 1.5f, 2, 0.5f, 2.0f, out);
                assertTrue(out.isFinite());
                maxComponent = Math.max(maxComponent, Math.max(Math.abs(out.x), Math.max(Math.abs(out.y), Math.abs(out.z))));
            }
            long elapsedMs = (System.nanoTime() - t0) / 1_000_000L;
            assertTrue(maxComponent > 0.1f && maxComponent < 2.0f, q + " normalized curl range sanity: max=" + maxComponent);
            assertTrue(elapsedMs < 2000L, q + ": 50k 2-octave curl samples should run well under 2s, took " + elapsedMs + "ms");
        }
    }

    @Test
    void handlesExtremeCoordinatesAndNonFiniteInputsSafely() {
        var out = new Vector3f();
        for (var q : NoiseSetting.Quality.values()) {
            CurlNoise3D.sample(q, 1_000_000.3, -1_000_000.7, 5_000_000.1,
                    100f, 4, 0.5f, 4.0f, out);
            assertTrue(out.isFinite(), q + " must stay finite at extreme world coords * high freq: " + out);
            assertTrue(out.length() < 5f, q + " amplitude must remain bounded at extreme coords: " + out);

            CurlNoise3D.sample(q, Double.NaN, 0.0, 0.0, 1f, 1, 0.5f, 2f, out);
            assertEquals(new Vector3f(0f, 0f, 0f), out);
            CurlNoise3D.sample(q, 0.0, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 1f, 1, 0.5f, 2f, out);
            assertEquals(new Vector3f(0f, 0f, 0f), out);
        }
    }
}
