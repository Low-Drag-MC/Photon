package com.lowdragmc.photon.client.compat.iris.cut;

import org.junit.jupiter.api.Test;

import java.util.Random;
import java.util.function.DoubleUnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ToneCurveTest {
    /** What a pack shows for a scene brightness. */
    private static final DoubleUnaryOperator REINHARD = x -> Math.pow(x / (1 + x), 1 / 2.2);

    private static float[] greys(DoubleUnaryOperator curve) {
        float[] pixels = new float[TonePatches.COUNT * 4];
        for (int i = 0; i < TonePatches.COUNT; i++) {
            double value = i < ToneCurve.BLACKS ? 0 : Math.pow(2, ToneCurve.grey(i));
            set(pixels, i, (float) curve.applyAsDouble(value));
        }
        return pixels;
    }

    private static void set(float[] pixels, int patch, float shown) {
        for (int c = 0; c < 3; c++) pixels[patch * 4 + c] = shown;
    }

    @Test
    void theRangeIsWhatThePackTellsApart() {
        var curve = ToneCurve.of(greys(x -> x / (1 + x)), 0);
        assertNotNull(curve);
        assertEquals(0, curve.haze(), 1e-4);
        // the greys shown as 1/255 and as 0.98
        assertEquals(Math.log(1 / 254.0) / Math.log(2), curve.darkest(), 0.7);
        assertEquals(Math.log(49) / Math.log(2), curve.brightest(), 0.7);
    }

    @Test
    void hazeIsWhatBlackShowsAs() {
        var curve = ToneCurve.of(greys(x -> 0.2 + 0.8 * REINHARD.applyAsDouble(x)), 0);
        assertNotNull(curve);
        assertEquals(0.2, curve.haze(), 0.01);
        assertEquals(1, curve.top(), 0.01);
    }

    @Test
    void aFewPatchesOnABrightSpotChangeLittle() {
        float[] pixels = greys(REINHARD);
        var clean = ToneCurve.of(pixels, 0);
        for (int i = 0; i < TonePatches.COUNT; i += 97) set(pixels, i, 1);
        var spotted = ToneCurve.of(pixels, 0);
        assertNotNull(clean);
        assertNotNull(spotted);
        assertEquals(clean.haze(), spotted.haze(), 0.05);
        assertEquals(clean.brightest(), spotted.brightest(), 1.5);
    }

    @Test
    void anUnevenPlaceIsWorseThanAnEvenOne() {
        var even = ToneCurve.of(greys(REINHARD), 0);
        var random = new Random(3);
        // fog over half of the patches lets through half of the light
        var uneven = ToneCurve.of(greys(x -> REINHARD.applyAsDouble(random.nextBoolean() ? x : x / 2)), 0);
        assertNotNull(even);
        assertNotNull(uneven);
        assertEquals(0, even.unevenness(), 1f / 255);
        assertTrue(uneven.unevenness() > 4f / 255, () -> "unevenness " + uneven.unevenness() * 255);
        assertTrue(uneven.disturbance() > even.disturbance());
    }

    @Test
    void aBlackScreenHasNoCurve() {
        assertNull(ToneCurve.of(greys(x -> 0), 0));
        assertNull(ToneCurve.of(greys(x -> 0.1 * REINHARD.applyAsDouble(x)), 0));
    }

    @Test
    void laterRowsAreReadFromTheirOwnPlace() {
        float[] pixels = new float[TonePatches.COUNT * 8];
        System.arraycopy(greys(REINHARD), 0, pixels, TonePatches.COUNT * 4, TonePatches.COUNT * 4);
        assertNull(ToneCurve.of(pixels, 0));
        assertNotNull(ToneCurve.of(pixels, TonePatches.COUNT));
        assertEquals(0, ToneCurve.response(pixels, 0));
        assertTrue(ToneCurve.response(pixels, TonePatches.COUNT) > 0.9);
    }

    @Test
    void onlyAPictureOfTheGreysResponds() {
        var random = new Random(7);
        assertTrue(ToneCurve.response(greys(REINHARD), 0) > 0.9);
        assertTrue(ToneCurve.response(greys(x -> REINHARD.applyAsDouble(x) * 0.7 + random.nextDouble() * 0.3), 0) > 0.7);
        assertEquals(0, ToneCurve.response(greys(x -> 0.5), 0));
        assertTrue(ToneCurve.response(greys(x -> random.nextDouble()), 0) < 0.2);
        // a mask: only the darkest greys do anything, and there and back again
        assertTrue(ToneCurve.response(greys(x -> x > 0.01 && x < 1 ? 1 : 0), 0) < 0.6);
    }
}
