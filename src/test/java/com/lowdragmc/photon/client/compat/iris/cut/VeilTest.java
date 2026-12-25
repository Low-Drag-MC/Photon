package com.lowdragmc.photon.client.compat.iris.cut;

import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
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

    /** Light of ours, given as much as is wanted by then. */
    private static void cameOut(Veil veil, float brighter, float weight, long now) {
        veil.cameOut(brighter, veil.stops(), weight, now);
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
            cameOut(veil, 3.3f, 0.5f, now);
            veil.look(through(0.1f, 1), skyWithALayer(), 0, MIDDLE, 0.5f, true, now += BETWEEN);
        }
        assertEquals(3.3, veil.stops(), 0.01);
    }

    @Test
    void itOnlyCountsWhileItIsFresh() {
        for (boolean changed : new boolean[]{true, false}) {
            var veil = before(sky(), 1, 1);
            cameOut(veil, 3, 1, now);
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
            cameOut(veil, 4, 1, now);
            for (int i = 0; i < 12; i++) look(veil, 1, sky(), 0.5f, false);
            assertEquals(4, veil.stops(), 0.01);
        }
    }

    @Test
    void lightOfOursThatDoesNotSayHoldsItNoLonger() {
        // as a white one: by the light around alone, nothing may lie over anything here
        var veil = before(sky(), 1, 1);
        cameOut(veil, 3, 1, now);
        for (int i = 0; i < 15; i++) {
            look(veil, 1, sky(), 1, true);
            cameOut(veil, Float.NaN, 1, now);
        }
        assertEquals(3, veil.stops(), 0.01);
        for (int i = 0; i < 10; i++) {
            look(veil, 1, sky(), 1, true);
            cameOut(veil, Float.NaN, 1, now);
        }
        assertEquals(0, veil.stops(), 0.01);
    }

    @Test
    void itCountsNoMoreInAnotherView() {
        // something flashed before the ground, and before the sky the next one is about to
        var veil = before(sky(), 1, 1);
        cameOut(veil, 0, 1, now);
        look(veil, 1, sky(), 1, false);
        assertTrue(veil.isKnown(now));
        look(veil, 0.1f, sky(), 1, false);
        assertFalse(veil.isKnown(now));
        assertEquals(3.3, veil.stops(), 0.6);
        // and the other way round
        cameOut(veil, 4, 1, now);
        look(veil, 0.1f, sky(), 1, true);
        look(veil, 0.1f, sky(), 1, false);
        assertEquals(4, veil.stops(), 0.01);
        look(veil, 1, sky(), 1, false);
        assertEquals(0, veil.stops(), 0.01);
    }

    @Test
    void anotherViewIsLookedAtWithoutLightOfOursThatTellsNothing() {
        var veil = before(sky(), 1, 1);
        look(veil, 1, sky(), 0.5f, true);
        assertFalse(veil.needsALookWithout(now));
        look(veil, 0.1f, sky(), 0.5f, true);
        assertTrue(veil.needsALookWithout(now));
        // it stays so when it is turned back in between
        look(veil, 1, sky(), 0.5f, true);
        assertTrue(veil.needsALookWithout(now));
        // one look has to do, for it is back in the next frame
        look(veil, 0.1f, sky(), 0.5f, false);
        assertFalse(veil.needsALookWithout(now));
        assertEquals(3.3, veil.stops(), 0.6);
        look(veil, 0.1f, sky(), 0.5f, true);
        assertFalse(veil.needsALookWithout(now));
    }

    @Test
    void norIsItNeededWhereItTells() {
        var veil = new Veil();
        look(veil, 0.1f, skyWithALayer(), 0.5f, true);
        assertTrue(veil.needsALookWithout(now), "never seen without");
        cameOut(veil, 3, 0.5f, now);
        assertFalse(veil.needsALookWithout(now));
        assertTrue(veil.needsALookWithout(now + 3000));
    }

    @Test
    void lightOfOursThatNeverSaidMakesNoGuessKnown() {
        var veil = before(sky(), 0.1f, 1);
        assertTrue(veil.stops() > 2);
        for (int i = 0; i < 20; i++) {
            cameOut(veil, Float.NaN, 0.5f, now);
            assertFalse(veil.isKnown(now));
            look(veil, 0.95f, sky(), 0.5f, true);
        }
        assertEquals(0, veil.stops(), 0.01);
    }

    @Test
    void lightOfOursThatCameOutAsMeantIsBehindNoVeil() {
        for (float brighter : new float[]{0, 0.45f}) {
            var veil = before(sky(), 0.1f, 1);
            for (int i = 0; i < 20; i++) cameOut(veil, brighter, 1, now);
            assertEquals(0, veil.stops(), 0.01, String.valueOf(brighter));
        }
        // seen to come out twice as bright, which by the light around alone would be no more than bloom
        var veil = before(sky(), 1, 1);
        for (int i = 0; i < 20; i++) cameOut(veil, 1.2f, 1, now);
        assertEquals(1.2, veil.stops(), 0.01);
    }

    /**
     * In the rain of some packs a layer that is twice as bright comes out many times so. What is told of it is of some
     * frames ago, too, and by then it was given something else.
     */
    @Test
    void itSettlesWhereTheBrighterOneIsLaidOverMore() {
        for (float steep : new float[]{0.5f, 2, 5, 12}) {
            var veil = before(sky(), 1, 1);
            var late = new ArrayDeque<float[]>();
            // the ground, the sky, a darker one, and back
            for (float right : new float[]{0, 2, 3, 0}) {
                for (int frame = 0; frame < 100; frame++) {
                    float given = veil.stops();
                    late.add(new float[]{Math.max(0, right + (right - given) * steep), given});
                    if (late.size() > 3) {
                        float[] told = late.remove();
                        veil.cameOut(told[0], told[1], 0.5f, now += 16);
                    }
                    if (frame > 60) assertEquals(right, veil.stops(), 0.1, right + " at " + steep + ", frame " + frame);
                }
            }
        }
    }

    @Test
    void whatIsToldOfLightGivenSomethingElseMovesNothing() {
        var veil = before(sky(), 1, 1);
        cameOut(veil, 4, 0.5f, now);
        float stops = veil.stops();
        veil.cameOut(4, 0, 0.5f, now);
        assertEquals(stops, veil.stops());
        // but it is still there
        look(veil, 1, sky(), 1, true);
        assertEquals(stops, veil.stops());
    }

    @Test
    void lightOfOursIsMeasuredThroughThickerOnes() {
        var veil = before(sky(), 1, 1);
        cameOut(veil, 8, 1, now);
        look(veil, 1, sky(), 1, true);
        assertFalse(veil.isThick());
        assertEquals(8, veil.stops(), 0.01);
        cameOut(veil, 20, 1, now);
        look(veil, 1, sky(), 1, true);
        assertTrue(veil.isThick());
    }

    @Test
    void itIsAGuessAgainOnceLightOfOursHadToGo() {
        var veil = before(sky(), 1, 1);
        cameOut(veil, 7, 1, now);
        veil.hadToGo();
        assertFalse(veil.isKnown(now));
        look(veil, 0.01f, sky(), 1, false);
        assertTrue(veil.isThick());
        look(veil, 1, sky(), 1, false);
        assertFalse(veil.isThick());
        assertEquals(0, veil.stops(), 0.01);
    }

    @Test
    void lightOfOursStaysAsBrightWhenItIsMeasuredElsewhere() {
        var known = before(sky(), 1, 1);
        cameOut(known, 6, 1, now);
        // where twice, a quarter, and next to none of the light does for a patch
        float[] more = {1, -2, -8}, expected = {7, 4, 0};
        for (int i = 0; i < more.length; i++) {
            var there = before(sky(), 0.3f, 1);
            there.comeFrom(known, more[i]);
            assertEquals(expected[i], there.stops(), 0.01);
            assertTrue(there.isKnown(now));
        }
        // while the pack is not followed no guess takes its place
        now += 2000;
        look(known, 1, sky(), 0, true);
        var there = before(sky(), 1, 1);
        there.comeFrom(known, 0);
        assertEquals(6, there.stops(), 0.01);
        look(known, 1, sky(), 1, true);
        var later = before(sky(), 1, 1);
        later.comeFrom(known, 0);
        assertEquals(0, later.stops(), 0.01);
    }

    @Test
    void lightOfOursStaysInWhileItKeepsThePackFromBeingFollowed() {
        var veil = before(sky(), 1, 1);
        cameOut(veil, 7, 1, now);
        for (int i = 0; i < 40; i++) {
            cameOut(veil, Float.NaN, 0, now);
            look(veil, 1, sky(), 0, true);
            assertFalse(veil.isThick());
            assertEquals(7, veil.stops(), 0.01);
        }
        // nor is it held back as much once the camera has turned
        look(veil, 0.1f, sky(), 0, true);
        assertTrue(veil.needsALookWithout(now));
        look(veil, 0.1f, sky(), 0, false);
        assertEquals(3.3, veil.stops(), 0.6);
    }

    @Test
    void itIsNoLongerWaryOnceTheCameraHasTurned() {
        var veil = before(sky(), 1, 1);
        for (int i = 0; i < 20; i++) cameOut(veil, 0, 0.5f, now);
        for (int i = 0; i < 4; i++) cameOut(veil, 6, 0.5f, now);
        assertEquals(6, veil.stops(), 0.8);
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
