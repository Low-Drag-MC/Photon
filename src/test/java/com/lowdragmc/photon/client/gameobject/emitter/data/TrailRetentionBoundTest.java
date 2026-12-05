package com.lowdragmc.photon.client.gameobject.emitter.data;

import com.lowdragmc.lowdraglib2.math.curve.ExplicitCubicBezierCurve2;
import com.lowdragmc.lowdraglib2.registry.AutoRegistry;
import com.lowdragmc.photon.PhotonRegistries;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.RandomConstant;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.Curve;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.ECBCurves;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.RandomCurve;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The Window-mode retention must be a real upper bound of the trail lifetime, not a sampled guess. */
class TrailRetentionBoundTest {

    @BeforeAll
    static void initNumberFunctionRegistry() {
        if (PhotonRegistries.NUMBER_FUNCTIONS == null) {
            PhotonRegistries.NUMBER_FUNCTIONS = AutoRegistry.LDLibRegisterClient.create(
                    ResourceLocation.fromNamespaceAndPath("photon", "number_function"),
                    NumberFunction.class, AutoRegistry::noArgsCreator);
        }
    }

    private static ExplicitCubicBezierCurve2 line(float x0, float y0, float x1, float y1) {
        return new ExplicitCubicBezierCurve2(new Vector2f(x0, y0),
                new Vector2f(x0 + (x1 - x0) / 3f, y0 + (y1 - y0) / 3f),
                new Vector2f(x0 + 2f * (x1 - x0) / 3f, y0 + 2f * (y1 - y0) / 3f),
                new Vector2f(x1, y1));
    }

    /** 0.1 everywhere but a spike to 1.0 at t = 0.53, between the old estimator's 1/16 sample points. */
    static Curve narrowPeak() {
        var curve = new Curve(0f, 1f, 0f, 1f, 0.1f, "lifetime", "trail length");
        var segments = curve.getCurves().getSegments();
        segments.clear();
        segments.add(line(0f, 0.1f, 0.52f, 0.1f));
        segments.add(line(0.52f, 0.1f, 0.53f, 1f));
        segments.add(line(0.53f, 1f, 0.54f, 0.1f));
        segments.add(line(0.54f, 0.1f, 1f, 0.1f));
        return curve;
    }

    private static float sampledMax(NumberFunction fn, int samples) {
        float max = 0f;
        for (int i = 0; i <= samples; i++) {
            max = Math.max(max, fn.get(i / (float) samples, () -> 0.5f).floatValue());
        }
        return max;
    }

    @Test
    void narrowCurvePeakIsCoveredWhereSamplingMissesIt() {
        var curve = narrowPeak();
        assertEquals(1f, curve.get(0.53f, () -> 0f).floatValue(), 1e-4f);
        assertEquals(0.1f, sampledMax(curve, 16), 1e-4f, "the old 17-sample estimate misses the peak");
        float bound = TrailsSetting.Runtime.upperBound(curve);
        assertTrue(bound >= 1f - 1e-5f, "bound " + bound);
        assertTrue(bound <= 1f + 1e-5f, "a linear peak is bounded tightly, got " + bound);
    }

    @Test
    void bezierOvershootStaysUnderTheControlPointHull() {
        // control points at 1.6 lift the middle of the curve above both ends (peak 1.2 at t = 0.5)
        var curve = new Curve(0f, 2f, 0f, 2f, "lifetime", "trail length",
                new ECBCurves(0f, 0f, 0.3f, 0.8f, 0.7f, 0.8f, 1f, 0f));
        float bound = TrailsSetting.Runtime.upperBound(curve);
        float dense = sampledMax(curve, 4096);
        assertTrue(dense > 1.1f, "the curve really overshoots its endpoints: " + dense);
        assertTrue(bound >= dense, "bound " + bound + " < sampled max " + dense);
    }

    @Test
    void randomCurveAndConstantsAreBounded() {
        var low = new ECBCurves(0f, 0.1f, 0.33f, 0.1f, 0.66f, 0.1f, 1f, 0.1f);
        var high = new ECBCurves(0f, 0.2f, 0.33f, 0.2f, 0.66f, 0.9f, 1f, 0.4f);
        var random = new RandomCurve(0f, 1f, 0f, 1f, "lifetime", "trail length", low, high);
        float bound = TrailsSetting.Runtime.upperBound(random);
        for (float r : new float[]{0f, 0.5f, 1f}) {
            assertTrue(bound >= sampledMaxRandom(random, r), "random " + r);
        }
        assertEquals(0.9f, bound, 1e-5f);
        assertEquals(3f, TrailsSetting.Runtime.upperBound(new RandomConstant(3f, 1f)), 1e-6f);
        assertEquals(0.25f, TrailsSetting.Runtime.upperBound(NumberFunction.constant(0.25f)), 1e-6f);
        assertEquals(0f, TrailsSetting.Runtime.upperBound(NumberFunction.constant(-2f)), 1e-6f);
    }

    /** The largest |x| of the field the size module multiplies by, gain included, over a spread of positions. */
    private static float largestField(NoiseSetting.Quality quality, float frequency, boolean damping) {
        var out = new Vector3f();
        float largest = 0f;
        for (int i = 0; i < 4000; i++) {
            CurlNoise3D.sample(quality, i * 0.37, i * 0.11, i * 0.23, frequency, 2, 0.5f, 2f, out);
            largest = Math.max(largest, Math.abs(out.x) * CurlNoise3D.frequencyGain(damping, frequency));
        }
        return largest;
    }

    @Test
    void undampedNoiseIsBoundedWithItsFrequency() {
        var size = NumberFunction.constant(0.5f);
        var strength = NumberFunction.constant(1f);
        for (var quality : NoiseSetting.Quality.values()) {
            float undamped = largestField(quality, 3f, false);
            assertTrue(undamped > 1f, quality + " undamped at frequency 3 the field passes 1: " + undamped);
            float factor = TrailsSetting.Runtime.noiseSizeFactor(size, strength, false, 3f, null);
            assertTrue(1f + 0.5f * undamped <= factor, quality + " factor " + factor + " < 1 + 0.5 * " + undamped);

            float damped = largestField(quality, 3f, true);
            float dampedFactor = TrailsSetting.Runtime.noiseSizeFactor(size, strength, true, 3f, null);
            assertTrue(1f + 0.5f * damped <= dampedFactor, quality + " damped factor " + dampedFactor + " vs field " + damped);
            assertEquals(2f, dampedFactor, 1e-6f, "damping keeps the old ceiling");
        }
        assertEquals(1f + 2f * 0.5f * 3f, TrailsSetting.Runtime.noiseSizeFactor(size, NumberFunction.constant(-3f), true, 3f, null),
                1e-6f, "the strength scales the size noise too");
    }

    @Test
    void aRemapCurveIsTheFieldsBoundBeforeTheGain() {
        // the remap replaces the field with its own value, here never past 0.4 in either direction; undamped, Unity
        // then multiplies it by the frequency
        var remap = new Curve(-1f, 1f, -1f, 1f, "base noise", "remap result",
                new ECBCurves(0f, 0.3f, 1f / 3f, 0.4f, 2f / 3f, 0.6f, 1f, 0.7f));
        float factor = TrailsSetting.Runtime.noiseSizeFactor(NumberFunction.constant(2f), NumberFunction.constant(1f),
                false, 5f, remap);
        assertEquals(1f + 0.4f * 5f * 2f, factor, 1e-5f);
        float damped = TrailsSetting.Runtime.noiseSizeFactor(NumberFunction.constant(2f), NumberFunction.constant(1f),
                true, 5f, remap);
        assertEquals(1f + 0.4f * 2f, damped, 1e-5f);
    }

    private static float sampledMaxRandom(RandomCurve curve, float random) {
        float max = 0f;
        for (int i = 0; i <= 512; i++) {
            max = Math.max(max, curve.get(i / 512f, () -> random).floatValue());
        }
        return max;
    }
}
