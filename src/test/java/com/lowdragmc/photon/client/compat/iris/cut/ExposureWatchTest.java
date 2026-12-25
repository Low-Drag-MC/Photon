package com.lowdragmc.photon.client.compat.iris.cut;

import org.junit.jupiter.api.Test;

import java.util.function.DoubleUnaryOperator;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExposureWatchTest {
    private static final long STEP_MS = 50;

    private static float[] greys(double exposure, double glow) {
        return shownAs(exposure, 0.25 * Math.pow(2, exposure) + glow);
    }

    /** What the greys show as under an exposure in stops, with that much light all over the screen. */
    static float[] shownAs(double exposure, double haze) {
        float[] greys = new float[37];
        for (int i = 0; i < greys.length; i++) {
            double light = Math.pow(2, exposure - 16 + i * 0.85) + haze;
            greys[i] = (float) Math.pow(light / (1 + light), 1 / 2.2);
        }
        return greys;
    }

    /** Looks at an exposure that is a function of the seconds, from one of them to another. */
    private static void look(ExposureWatch watch, double from, double to, DoubleUnaryOperator exposure) {
        for (long at = Math.round(from * 1000); at <= to * 1000; at += STEP_MS) {
            watch.add(greys(exposure.applyAsDouble(at / 1000.0), 0), 0, at);
        }
    }

    private static ExposureWatch after(double seconds, DoubleUnaryOperator exposure) {
        var watch = new ExposureWatch();
        look(watch, 0, seconds, exposure);
        return watch;
    }

    @Test
    void withoutAPastItMayBeMoving() {
        for (var watch : new ExposureWatch[]{new ExposureWatch(), after(0, t -> -3), after(0.1, t -> -3)}) {
            assertTrue(watch.isNew());
            assertFalse(watch.isKnown());
            assertTrue(watch.isMoving());
            assertFalse(watch.isAtRest());
        }
        var watch = after(0.15, t -> -3);
        assertFalse(watch.isNew());
        assertTrue(watch.isKnown());
        assertFalse(watch.isMoving());
        assertFalse(watch.isAtRest(), "not for long enough");
        assertTrue(after(0.5, t -> -3).isAtRest());
        watch.forget();
        assertTrue(watch.isNew());
        assertFalse(watch.isKnown());
        assertTrue(watch.isMoving());
    }

    @Test
    void anUnsteadyLookIsNoMove() {
        // the most any of the packs does at rest
        for (double seconds : new double[]{0.15, 0.2, 0.25, 2}) {
            assertFalse(after(seconds, t -> -3 + 0.02 * Math.sin(t * 40)).isMoving(), "after " + seconds);
        }
    }

    @Test
    void aStepOutOfACaveIsAMoveUntilThePackHasFollowed() {
        DoubleUnaryOperator following = t -> 9 * Math.exp(-t) - 3;
        // to begin with all but the darkest greys show as white, and stay so
        for (double seconds : new double[]{0.15, 0.5, 1, 3}) {
            assertTrue(after(seconds, following).isMoving(), "after " + seconds);
        }
        assertFalse(after(6, following).isMoving());
    }

    @Test
    void whatWasBeforeTheWindowIsForgotten() {
        DoubleUnaryOperator stopping = t -> t < 2 ? -t * 2 : -4;
        assertTrue(after(2.2, stopping).isMoving());
        assertFalse(after(3, stopping).isMoving());
    }

    @Test
    void inAnotherPlaceItStartsOverButKnowsWhatItKnew() {
        var watch = after(1, t -> -3);
        watch.startOver();
        assertTrue(watch.isNew());
        assertFalse(watch.isMoving());
        look(watch, 1.05, 1.4, t -> -2);
        assertFalse(watch.isMoving(), "the greys show differently for another reason");
        look(watch, 1.45, 1.7, t -> -2 + (t - 1.4) * 2);
        assertTrue(watch.isMoving());
        watch.startOver();
        look(watch, 1.75, 1.8, t -> -1);
        assertTrue(watch.isMoving(), "until there is something newer");
        look(watch, 1.85, 2, t -> -1);
        assertFalse(watch.isMoving());
    }

    @Test
    void theBloomOfOurOwnLightIsNoMove() {
        var watch = after(1, t -> -3);
        for (long at = 1050; at <= 1400; at += STEP_MS) watch.add(greys(-3, 0.2), 0.2f, at);
        assertFalse(watch.isMoving());
        // and does not hide one, however it flickers
        for (long at = 1450; at <= 2000; at += STEP_MS) {
            float glow = at % 100 == 0 ? 0.2f : 0.22f;
            watch.add(greys(-3 + (at - 1450) / 500.0, glow), glow, at);
        }
        assertTrue(watch.isMoving());
    }

    @Test
    void whatHasGoneAndComeBackWasNotAtRest() {
        assertTrue(after(1, t -> -3).isAtRest());
        assertFalse(after(1, t -> -3 + Math.sin(t * 2 * Math.PI) / 2).isAtRest());
        // nor is what our own light has just moved
        var watch = after(1, t -> -3);
        watch.add(greys(-3, 0), 0.05f, 1050);
        watch.add(greys(-3, 0), 0, 1100);
        watch.add(greys(-3, 0), 0, 1500);
        assertFalse(watch.isMoving());
        assertFalse(watch.isAtRest());
        watch.add(greys(-3, 0), 0, 1600);
        assertTrue(watch.isAtRest());
    }

    @Test
    void aFewFramesASecondAreEnough() {
        var watch = new ExposureWatch();
        for (int i = 0; i < 4; i++) watch.add(greys(-3, 0), 0, i * 700L);
        assertFalse(watch.isMoving());
        watch.add(greys(0, 0), 0, 4 * 700L);
        assertTrue(watch.isMoving());
    }

    @Test
    void nothingIsKnownAfterALongGap() {
        var watch = after(1, t -> -3);
        watch.add(greys(-1, 0), 0, 20_000);
        assertFalse(watch.isKnown());
        assertTrue(watch.isMoving());
    }
}
