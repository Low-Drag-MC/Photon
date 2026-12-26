package com.lowdragmc.photon.client.compat.iris.cut;

import org.junit.jupiter.api.Test;

import java.util.Random;
import java.util.function.DoubleUnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ToneScaleTest {
    /** What a pack shows for a scene brightness. */
    private static final DoubleUnaryOperator REINHARD = x -> Math.pow(x / (1 + x), 1 / 2.2);

    /** Under light that is only red. */
    private static float[] greys(DoubleUnaryOperator curve, double red) {
        float[] pixels = new float[TonePatches.COUNT * 4];
        for (int i = 0; i < TonePatches.COUNT; i++) {
            double value = i < ToneCurve.BLACKS ? 0 : Math.pow(2, ToneCurve.grey(i));
            for (int c = 0; c < 3; c++) pixels[i * 4 + c] = (float) curve.applyAsDouble(value + (c == 0 ? red : 0));
        }
        return pixels;
    }

    private static double light(int step) {
        return Math.pow(2, ToneCurve.DARKEST + (ToneCurve.BRIGHTEST - ToneCurve.DARKEST) * (step - 1.0) / (ToneScale.STEPS - 2));
    }

    private static void assertShows(DoubleUnaryOperator curve, ToneScale scale, double tolerance) {
        for (int c = 0; c < 3; c++) {
            assertEquals(0, scale.shown(0, c));
            for (int step = 1; step < ToneScale.STEPS; step++) {
                assertEquals(curve.applyAsDouble(light(step)), scale.shown(step, c), tolerance, "step " + step + " of " + c);
            }
        }
    }

    @Test
    void untilThereWasALookItIsWhatTheScreenShows() {
        assertShows(x -> Math.pow(Math.min(x, 1), 1 / 2.2), new ToneScale(), 1e-3);
    }

    @Test
    void aLittleLightOverTheGreysIsNoPartOfIt() {
        var scale = new ToneScale();
        scale.look(greys(REINHARD, 0.01), 0, 0.12f, 0);
        assertShows(REINHARD, scale, 0.03);
    }

    @Test
    void noiseDoesNotMakeItGoDown() {
        var random = new Random(5);
        float[] pixels = greys(REINHARD, 0);
        for (int i = 0; i < pixels.length; i++) pixels[i] += (float) (random.nextGaussian() * 0.04);
        for (int i = 0; i < pixels.length; i += 388) pixels[i] = Float.NaN;
        var scale = new ToneScale();
        scale.look(pixels, 0, 0, 0);
        for (int step = 1; step < ToneScale.STEPS; step++) {
            assertTrue(scale.shown(step, 1) >= scale.shown(step - 1, 1), "step " + step);
        }
        assertShows(REINHARD, scale, 0.08);
    }

    @Test
    void theLeastDisturbedLookIsTheOneThatCounts() {
        DoubleUnaryOperator darker = x -> REINHARD.applyAsDouble(x / 16);
        var scale = new ToneScale();
        // worse than none
        scale.look(greys(darker, 0), 0, 0.5f, 0);
        assertShows(x -> Math.pow(Math.min(x, 1), 1 / 2.2), scale, 1e-3);
        scale.look(greys(REINHARD, 0), 0, 0.1f, 1000);
        scale.look(greys(darker, 0), 0, 0.2f, 2000);
        assertShows(REINHARD, scale, 0.02);
        scale.look(greys(darker, 0), 0, 0.05f, 2001);
        assertShows(darker, scale, 0.02);
    }

    @Test
    void anOldLookGivesWayToAWorseOne() {
        DoubleUnaryOperator darker = x -> REINHARD.applyAsDouble(x / 16);
        var scale = new ToneScale();
        scale.look(greys(REINHARD, 0), 0, 0.02f, 0);
        scale.look(greys(darker, 0), 0, 0.12f, 20_000);
        assertShows(REINHARD, scale, 0.02);
        scale.look(greys(darker, 0), 0, 0.12f, 30_000);
        assertShows(darker, scale, 0.02);
    }

    @Test
    void laterRowsAreReadFromTheirOwnPlace() {
        float[] pixels = new float[TonePatches.COUNT * 8];
        System.arraycopy(greys(REINHARD, 0), 0, pixels, TonePatches.COUNT * 4, TonePatches.COUNT * 4);
        var scale = new ToneScale();
        scale.look(pixels, TonePatches.COUNT, 0, 0);
        assertShows(REINHARD, scale, 0.02);
    }
}
