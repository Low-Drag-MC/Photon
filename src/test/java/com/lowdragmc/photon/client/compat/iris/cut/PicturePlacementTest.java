package com.lowdragmc.photon.client.compat.iris.cut;

import com.lowdragmc.photon.client.compat.iris.cut.PicturePlacement.Gain;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PicturePlacementTest {

    private interface Picture {
        double at(double u, double v);
    }

    /** A dark ground, a brighter sky with a gradient, and a few things in between. */
    private static final Picture SCENE = (u, v) -> {
        double light = v < 0.45 ? 0.2 + 0.1 * u : 2 + 3 * v + u;
        if (u > 0.2 && u < 0.4 && v > 0.3 && v < 0.7) light = 0.05;
        if (Math.hypot(u - 0.75, v - 0.6) < 0.12) light = 12;
        return light;
    };

    /** The report as the GPU leaves it: the cut's buffer with the picture in the lower left, above it what is shown. */
    private static float[] report(Picture cut, double share, Picture shown, double rest) {
        float[] pixels = new float[PicturePlacement.REPORT_WIDTH * PicturePlacement.REPORT_HEIGHT * 4];
        for (int y = 0; y < PicturePlacement.CUT_HEIGHT; y++) {
            for (int x = 0; x < PicturePlacement.CUT_WIDTH; x++) {
                double u = (x + 0.5) / PicturePlacement.CUT_WIDTH / share, v = (y + 0.5) / PicturePlacement.CUT_HEIGHT / share;
                set(pixels, x, y, u < 1 && v < 1 ? cut.at(u, v) : rest);
            }
        }
        for (int y = 0; y < PicturePlacement.HEIGHT; y++) {
            for (int x = 0; x < PicturePlacement.WIDTH; x++) {
                set(pixels, x, PicturePlacement.CUT_HEIGHT + y,
                        shown.at((x + 0.5) / PicturePlacement.WIDTH, (y + 0.5) / PicturePlacement.HEIGHT));
            }
        }
        return pixels;
    }

    private static void set(float[] pixels, int x, int y, double value) {
        int at = (y * PicturePlacement.REPORT_WIDTH + x) * 4;
        for (int c = 0; c < 3; c++) pixels[at + c] = (float) value;
    }

    @Test
    void theWholeBufferIsTheUsualCase() {
        var placement = PicturePlacement.of(report(SCENE, 1, SCENE, 0));
        assertEquals(1, placement.share());
        assertEquals(1, placement.factor(), 0.02);
        assertTrue(placement.likeness() > 0.98, placement::toString);
    }

    @Test
    void aSmallerPictureIsFoundInTheLowerLeft() {
        for (double share : new double[]{0.75, 0.5, 1 / 1.5, 1 / 1.7}) {
            for (double rest : new double[]{0, 1}) {
                var placement = PicturePlacement.of(report(SCENE, share, SCENE, rest));
                assertEquals(share, placement.share(), 0.011, placement::toString);
                assertTrue(placement.likeness() > 0.95, placement::toString);
            }
        }
    }

    @Test
    void anExposureInBetweenIsAFactor() {
        var placement = PicturePlacement.of(report(SCENE, 1, (u, v) -> SCENE.at(u, v) * 3, 0));
        assertEquals(3, placement.factor(), 0.1);
        assertTrue(placement.likeness() > 0.98, placement::toString);
    }

    @Test
    void theFactorIsFoundAgainWhereThePictureIsKnownToLie() {
        for (double factor : new double[]{0.3, 1, 5}) {
            var placement = PicturePlacement.at(0.75f, Gain.UNKNOWN, report(SCENE, 0.75, (u, v) -> SCENE.at(u, v) * factor, 0));
            assertEquals(factor, placement.factor(), factor * 0.05);
            assertTrue(placement.likeness() > 0.95, placement::toString);
        }
    }

    /** In stops, what the tone curve pass takes off: nothing near, ever more towards the horizon, most in the sky. */
    private static final Picture TAKEN = (u, v) -> v < 0.45 ? 2 * v : 2;

    private static float[] report(Picture shown, Picture taken) {
        float[] pixels = report(SCENE, 1, shown, 0);
        for (int y = 0; y < PicturePlacement.HEIGHT; y++) {
            for (int x = 0; x < PicturePlacement.WIDTH; x++) {
                pixels[((PicturePlacement.CUT_HEIGHT + y) * PicturePlacement.REPORT_WIDTH + x) * 4 + 3] =
                        (float) taken.at((x + 0.5) / PicturePlacement.WIDTH, (y + 0.5) / PicturePlacement.HEIGHT);
            }
        }
        return pixels;
    }

    @Test
    void whetherWhatIsFarGetsItsLightBehindTheCutIsTold() {
        for (double factor : new double[]{1, 3}) {
            var before = PicturePlacement.of(report((u, v) -> SCENE.at(u, v) * factor, TAKEN));
            assertEquals(Gain.BEFORE_CUT, before.gain());
            assertEquals(factor, before.factor(), factor * 0.05);
            var after = PicturePlacement.of(report((u, v) -> SCENE.at(u, v) * factor * Math.pow(2, TAKEN.at(u, v)), TAKEN));
            assertEquals(Gain.AFTER_CUT, after.gain());
            assertEquals(factor, after.factor(), factor * 0.05);
            assertTrue(after.likeness() > 0.98, after::toString);
        }
    }

    @Test
    void whereAllOfItIsAsFarAwayNoFactorIsLikelier() {
        Picture taken = (u, v) -> 2;
        float[] before = report(SCENE, taken), after = report((u, v) -> SCENE.at(u, v) * 4, taken);
        assertEquals(Gain.BEFORE_CUT, PicturePlacement.of(before).gain());
        assertEquals(Gain.AFTER_CUT, PicturePlacement.of(after).gain());
        // but what was seen elsewhere counts for more
        assertEquals(Gain.AFTER_CUT, PicturePlacement.at(1, Gain.AFTER_CUT, before).gain());
        assertEquals(4, PicturePlacement.at(1, Gain.BEFORE_CUT, after).factor(), 0.2);
    }

    @Test
    void whereNothingIsTakenOffThereIsNothingToTell() {
        float[] pixels = report(SCENE, (u, v) -> 0);
        assertEquals(Gain.UNKNOWN, PicturePlacement.of(pixels).gain());
        assertEquals(Gain.AFTER_CUT, PicturePlacement.at(1, Gain.AFTER_CUT, pixels).gain());
    }

    @Test
    void bloomInBetweenIsNoFactor() {
        // some light everywhere: the darks move, the middle hardly
        var placement = PicturePlacement.of(report(SCENE, 1, (u, v) -> SCENE.at(u, v) + 0.02, 0));
        assertEquals(1, placement.factor(), 0.1);
        assertTrue(placement.likeness() > 0.9, placement::toString);
    }

    @Test
    void anotherPictureIsNotTaken() {
        var placement = PicturePlacement.of(report((u, v) -> 0.5 + 0.4 * Math.sin(u * 40) * Math.cos(v * 31), 1, SCENE, 0));
        assertTrue(placement.likeness() < 0.8, placement::toString);
    }

    @Test
    void anEvenPictureTellsNothing() {
        assertTrue(PicturePlacement.of(report((u, v) -> 1 + 0.05 * v, 1, (u, v) -> 1 + 0.05 * v, 0)).isEven());
        assertFalse(PicturePlacement.of(report(SCENE, 1, SCENE, 0)).isEven());
    }
}
