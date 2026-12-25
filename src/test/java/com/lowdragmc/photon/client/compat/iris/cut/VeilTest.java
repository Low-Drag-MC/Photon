package com.lowdragmc.photon.client.compat.iris.cut;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VeilTest {
    /** Of light through and through. */
    private static final float SKY = 0.1f;
    private static final float MIDDLE = 0.5f;

    /** What a pack shows of the greys that lets so much of them through, and of the sky the rest, times its exposure. */
    private static ToneCurve through(float share, float exposure) {
        float[] pixels = new float[TonePatches.COUNT * 4];
        for (int i = 0; i < TonePatches.COUNT; i++) {
            double grey = i < ToneCurve.BLACKS ? 0 : Math.pow(2, ToneCurve.grey(i));
            double light = (grey * share + SKY * (1 - share)) * exposure;
            Arrays.fill(pixels, i * 4, i * 4 + 4, (float) Math.pow(light / (1 + light), 1 / 2.2));
        }
        var curve = ToneCurve.of(pixels, 0);
        assertNotNull(curve);
        return curve;
    }

    private static float[] sky() {
        float[] around = new float[Veil.WIDTH * Veil.HEIGHT * 4];
        Arrays.fill(around, SKY);
        return around;
    }

    /** A bright one at the left edge, far from the middle. */
    private static float[] skyWithALayer() {
        float[] around = sky();
        for (int y = 0; y < Veil.HEIGHT; y++) {
            for (int x = 0; x < 3; x++) Arrays.fill(around, (y * Veil.WIDTH + x) * 4, (y * Veil.WIDTH + x) * 4 + 4, SKY * 200);
        }
        return around;
    }

    private static Veil before(float[] around, float share, float exposure) {
        var veil = new Veil();
        veil.look(through(share, exposure), around, MIDDLE, MIDDLE, 0.5f, false);
        return veil;
    }

    @Test
    void aThingIsShownByAsMuchAsThePatchesAreHeldBack() {
        // whatever the exposure is: it holds back large and small alike
        for (float exposure : new float[]{0.2f, 1, 5}) {
            for (float share : new float[]{0.3f, 0.1f}) {
                assertEquals(-Math.log(share) / Math.log(2), before(sky(), share, exposure).stops(), 0.6, share + " at " + exposure);
            }
        }
    }

    @Test
    void anOrdinaryBloomIsNoVeil() {
        for (float share : new float[]{1, 0.8f, 0.5f}) assertEquals(0, before(sky(), share, 1).stops());
    }

    @Test
    void aLampThatIsSeenIsNoVeilEither() {
        // its bloom lies over all of the dark around it, which by itself is not a tenth as bright
        var veil = new Veil();
        veil.look(through(0.8f, 1), skyWithALayer(), 0.1f, MIDDLE, 0.5f, false);
        assertEquals(0, veil.stops());
    }

    @Test
    void nothingIsMeasuredThroughAThickOne() {
        assertFalse(before(sky(), 0.1f, 1).isThick());
        var veil = before(sky(), 0.01f, 1);
        assertTrue(veil.isThick());
        // what has only just become thin enough may be too thick again in the next moment
        veil.look(through(1 / 24f, 1), sky(), MIDDLE, MIDDLE, 1, false);
        assertTrue(veil.isThick());
        assertFalse(before(sky(), 1 / 24f, 1).isThick());
        veil.look(through(0.1f, 1), sky(), MIDDLE, MIDDLE, 1, false);
        assertFalse(veil.isThick());
    }

    @Test
    void lightOfOursDoesNotLiftIt() {
        var veil = before(sky(), 0.1f, 1);
        float stops = veil.stops();
        for (int i = 0; i < 20; i++) veil.look(through(0.1f, 1), skyWithALayer(), MIDDLE, MIDDLE, 0.5f, true);
        assertEquals(stops, veil.stops(), 0.1);
    }

    @Test
    void itIsLeftBehindWithLightOfOursInThePicture() {
        var veil = before(sky(), 0.1f, 1);
        for (int i = 0; i < 20; i++) veil.look(through(0.95f, 1), skyWithALayer(), MIDDLE, MIDDLE, 0.5f, true);
        assertEquals(0, veil.stops(), 0.01);
    }

    @Test
    void itComesSlowlyAndNotAtAllWhileThePackIsNotFollowed() {
        var veil = before(sky(), 1, 1);
        veil.look(through(0.1f, 1), sky(), MIDDLE, MIDDLE, 0, false);
        assertEquals(0, veil.stops());
        veil.look(through(0.1f, 1), sky(), MIDDLE, MIDDLE, 0.5f, false);
        float half = veil.stops();
        veil.look(through(0.1f, 1), sky(), MIDDLE, MIDDLE, 1, false);
        assertEquals(half * 2, veil.stops(), 0.01);
    }

    @Test
    void blackShownAsNotQuiteBlackIsNoVeil() {
        // of a night it is many times as much light as there is
        float[] night = new float[Veil.WIDTH * Veil.HEIGHT * 4];
        Arrays.fill(night, 1e-6f);
        var veil = new Veil();
        veil.look(through(1 - 1e-3f, 1), night, MIDDLE, MIDDLE, 0.5f, false);
        assertEquals(0, veil.stops());
    }

    @Test
    void blackAroundIsNoVeil() {
        var veil = new Veil();
        veil.look(through(1, 1), new float[Veil.WIDTH * Veil.HEIGHT * 4], MIDDLE, MIDDLE, 0.5f, false);
        assertEquals(0, veil.stops());
    }
}
