package com.lowdragmc.photon.client.compat.iris.cut;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static com.lowdragmc.photon.client.compat.iris.cut.LightAround.HEIGHT;
import static com.lowdragmc.photon.client.compat.iris.cut.LightAround.WIDTH;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VeilTest {
    /** Of light through and through. */
    private static final float SKY = 0.1f;
    private static final float MIDDLE = 0.5f;
    /** Milliseconds between two looks. */
    private static final int BETWEEN = 100;

    private long now = 1000;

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

    private static float[] everywhere(float light) {
        float[] around = new float[WIDTH * HEIGHT];
        Arrays.fill(around, light);
        return around;
    }

    private static LightAround sky() {
        return new LightAround(everywhere(SKY));
    }

    /** A bright one at the left edge, far from the middle. */
    private static LightAround skyWithALayer() {
        float[] around = everywhere(SKY);
        for (int y = 0; y < HEIGHT; y++) Arrays.fill(around, y * WIDTH, y * WIDTH + 3, SKY * 200);
        return new LightAround(around);
    }

    private void look(Veil veil, float share, LightAround around, float weight, boolean changed) {
        veil.look(through(share, 1), around, MIDDLE, MIDDLE, weight, changed, now += BETWEEN);
    }

    private Veil before(LightAround around, float share, float exposure) {
        var veil = new Veil();
        veil.look(through(share, exposure), around, MIDDLE, MIDDLE, 0.5f, false, now += BETWEEN);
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
        veil.look(through(0.8f, 1), skyWithALayer(), 0.1f, MIDDLE, 0.5f, false, now);
        assertEquals(0, veil.stops());
    }

    @Test
    void nothingIsMeasuredThroughAThickOne() {
        assertFalse(before(sky(), 0.1f, 1).isThick());
        var veil = before(sky(), 0.01f, 1);
        assertTrue(veil.isThick());
        // what has only just become thin enough may be too thick again in the next moment
        look(veil, 1 / 24f, sky(), 1, false);
        assertTrue(veil.isThick());
        assertFalse(before(sky(), 1 / 24f, 1).isThick());
        look(veil, 0.1f, sky(), 1, false);
        assertFalse(veil.isThick());
    }

    @Test
    void lightOfOursDoesNotLiftIt() {
        var veil = before(sky(), 0.1f, 1);
        float stops = veil.stops();
        for (int i = 0; i < 20; i++) look(veil, 0.1f, skyWithALayer(), 0.5f, true);
        assertEquals(stops, veil.stops(), 0.1);
    }

    @Test
    void itIsLeftBehindWithLightOfOursInThePicture() {
        var veil = before(sky(), 0.1f, 1);
        for (int i = 0; i < 20; i++) look(veil, 0.95f, skyWithALayer(), 0.5f, true);
        assertEquals(0, veil.stops(), 0.01);
    }

    @Test
    void whatBecameOfLightOfOursCountsForMoreThanTheLightAround() {
        // the first look had light of ours all over the place, which left nothing to be seen of a veil
        var veil = new Veil();
        veil.look(through(0.1f, 1), skyWithALayer(), 0, MIDDLE, 0.5f, true, now);
        assertTrue(veil.stops() < 1, veil.toString());
        for (int i = 0; i < 20; i++) {
            veil.cameOut(3.3f, 0.5f, now);
            veil.look(through(0.1f, 1), skyWithALayer(), 0, MIDDLE, 0.5f, true, now += BETWEEN);
        }
        assertEquals(3.3, veil.stops(), 0.01);
    }

    @Test
    void itOnlyCountsWhileItIsFresh() {
        for (boolean changed : new boolean[]{true, false}) {
            var veil = before(sky(), 1, 1);
            veil.cameOut(3, 1, now);
            for (int i = 0; i < 15; i++) look(veil, 1, sky(), 1, changed);
            assertEquals(3, veil.stops(), 0.01);
            assertTrue(veil.isKnown(now));
            for (int i = 0; i < 10; i++) look(veil, 1, sky(), 1, changed);
            assertEquals(0, veil.stops(), 0.01);
            assertFalse(veil.isKnown(now));
        }
    }

    @Test
    void somethingThatFlashesIsDrawnAlikeEveryTime() {
        var veil = before(sky(), 1, 1);
        for (int flash = 0; flash < 5; flash++) {
            veil.cameOut(4, 1, now);
            for (int i = 0; i < 12; i++) look(veil, 1, sky(), 0.5f, false);
            assertEquals(4, veil.stops(), 0.01);
        }
    }

    @Test
    void itHoldsForAsLongAsThereIsLightOfOursThatDoesNotSay() {
        var veil = before(sky(), 1, 1);
        veil.cameOut(3, 1, now);
        for (int i = 0; i < 50; i++) {
            look(veil, 1, sky(), 1, true);
            veil.cameOut(Float.NaN, 1, now);
        }
        assertEquals(3, veil.stops(), 0.01);
    }

    @Test
    void lightOfOursThatNeverSaidMakesNoGuessKnown() {
        var veil = before(sky(), 0.1f, 1);
        assertTrue(veil.stops() > 2);
        for (int i = 0; i < 20; i++) {
            veil.cameOut(Float.NaN, 0.5f, now);
            assertFalse(veil.isKnown(now));
            look(veil, 0.95f, sky(), 0.5f, true);
        }
        assertEquals(0, veil.stops(), 0.01);
    }

    @Test
    void lightOfOursThatCameOutAsMeantIsBehindNoVeil() {
        for (float brighter : new float[]{0, 1}) {
            var veil = before(sky(), 0.1f, 1);
            veil.cameOut(brighter, 1, now);
            assertEquals(0, veil.stops(), String.valueOf(brighter));
        }
    }

    @Test
    void lightOfOursIsMeasuredThroughThickerOnes() {
        var veil = before(sky(), 1, 1);
        veil.cameOut(8, 1, now);
        look(veil, 1, sky(), 1, true);
        assertFalse(veil.isThick());
        assertEquals(8, veil.stops(), 0.01);
        veil.cameOut(20, 1, now);
        look(veil, 1, sky(), 1, true);
        assertTrue(veil.isThick());
    }

    @Test
    void itIsAGuessAgainOnceLightOfOursHadToGo() {
        var veil = before(sky(), 1, 1);
        veil.cameOut(7, 1, now);
        veil.hadToGo();
        assertFalse(veil.isKnown(now));
        look(veil, 0.01f, sky(), 1, false);
        assertTrue(veil.isThick());
        look(veil, 1, sky(), 1, false);
        assertFalse(veil.isThick());
        assertEquals(0, veil.stops(), 0.01);
    }

    @Test
    void anotherPlaceStartsWithWhatIsKnownOfTheOneBefore() {
        var known = before(sky(), 1, 1);
        known.cameOut(6, 1, now);
        var guessed = before(sky(), 0.3f, 1);
        guessed.comeFrom(known, now);
        assertEquals(6, guessed.stops(), 0.01);
        assertTrue(guessed.isKnown(now));
        // unless something newer is known of it, or nothing any more
        var newer = before(sky(), 1, 1);
        newer.cameOut(3, 1, now);
        newer.comeFrom(known, now);
        assertEquals(3, newer.stops(), 0.01);
        var later = before(sky(), 1, 1);
        later.comeFrom(newer, now + 2000);
        assertEquals(0, later.stops(), 0.01);
    }

    @Test
    void itComesSlowlyAndNotAtAllWhileThePackIsNotFollowed() {
        var veil = before(sky(), 1, 1);
        look(veil, 0.1f, sky(), 0, false);
        assertEquals(0, veil.stops());
        look(veil, 0.1f, sky(), 0.5f, false);
        float half = veil.stops();
        look(veil, 0.1f, sky(), 1, false);
        assertEquals(half * 2, veil.stops(), 0.01);
    }

    @Test
    void blackShownAsNotQuiteBlackIsNoVeil() {
        // of a night it is many times as much light as there is
        assertEquals(0, before(new LightAround(everywhere(1e-6f)), 1 - 1e-3f, 1).stops());
    }

    @Test
    void blackAroundIsNoVeil() {
        assertEquals(0, before(new LightAround(everywhere(0)), 1, 1).stops());
    }
}
