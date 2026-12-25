package com.lowdragmc.photon.client.compat.iris.cut;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static com.lowdragmc.photon.client.compat.iris.cut.LightAround.HEIGHT;
import static com.lowdragmc.photon.client.compat.iris.cut.LightAround.WIDTH;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OutcomeTest {
    private static final int PIXELS = WIDTH * HEIGHT;
    /** All of what is around is a layer's. */
    private static final LightAround LIT = light(1);

    /** So many pixels with the layer in all of them, and this share of each telling that it is so many times as bright. */
    private record Group(int pixels, float times, float share) {
    }

    private static LightAround light(float everywhere) {
        float[] light = new float[PIXELS];
        Arrays.fill(light, everywhere);
        return new LightAround(light);
    }

    private static float[] report(Group... groups) {
        float[] pixels = new float[PIXELS * 4];
        int next = 0;
        for (var group : groups) {
            for (int i = 0; i < group.pixels; i++, next++) {
                pixels[next * 4] = group.times * group.share;
                pixels[next * 4 + 1] = group.share;
                pixels[next * 4 + 2] = 1;
            }
        }
        for (int i = 0; i < PIXELS; i++) pixels[i * 4 + 3] = 1;
        return pixels;
    }

    private static float stops(Group... groups) {
        return Outcome.stops(report(groups), 1, LIT);
    }

    @Test
    void itIsWhatMostOfTheLayerCameOutAs() {
        assertEquals(2, stops(new Group(100, 4, 1)), 1e-3);
        // a sprinkle in front of something else, and the edges
        assertEquals(2, stops(new Group(40, 1, 0.2f), new Group(60, 4, 1), new Group(40, 32, 0.3f)), 1e-3);
    }

    @Test
    void onlyAsMuchAsIsOursOfTheLightAroundCounts() {
        assertEquals(Math.log(1 + 3 / 4f) / Math.log(2), Outcome.stops(report(new Group(100, 4, 1)), 1, light(4)), 1e-3);
        assertEquals(2, Outcome.stops(report(new Group(100, 4, 1)), 1, light(0.5f)), 1e-3);
    }

    @Test
    void aFewTexelsTellNothing() {
        assertTrue(Float.isNaN(stops()));
        assertTrue(Float.isNaN(stops(new Group(3, 4, 1 / 16f))));
        assertEquals(2, stops(new Group(8, 4, 1 / 16f)), 1e-3);
    }

    @Test
    void aLayerThatTellsNothingIsThereAllTheSame() {
        assertFalse(Outcome.areThere(report(), 1));
        assertTrue(Outcome.areThere(report(new Group(5, 0, 0)), 1));
        assertTrue(Float.isNaN(stops(new Group(5, 0, 0))));
    }

    @Test
    void layersThatAreGoneCountNoMore() {
        // the report keeps the size it had with more of them
        float[] pixels = Arrays.copyOf(report(new Group(100, 4, 1)), PIXELS * 8);
        System.arraycopy(report(new Group(300, 16, 1)), 0, pixels, PIXELS * 4, PIXELS * 4);
        assertEquals(2, Outcome.stops(pixels, 1, LIT), 1e-3);
        assertEquals(4, Outcome.stops(pixels, 2, LIT), 1e-3);
    }

    /**
     * A layer before a sky in a pack that lets so much of the picture through, and lays its bloom over it for the rest.
     * That reaches in other steps than is assumed of bloom.
     */
    private record Scene(float share, float sky, float[] meant, int left, int right) {
        private static final float[] LUMA = {0.2126f, 0.7152f, 0.0722f};

        /** What has to come through to show as this on the screen. */
        private static double light(double shown) {
            double linear = Math.pow(shown, 2.2);
            return linear / (1 - linear);
        }

        private static double shown(double light) {
            return Math.pow(light / (1 + light), 1 / 2.2);
        }

        /** What the layer gets, so many stops less than a patch that shows as meant. */
        private double given(int channel, double stops) {
            return light(meant[channel]) / share / Math.pow(2, stops);
        }

        private float luma(double stops) {
            double luma = 0;
            for (int c = 0; c < 3; c++) luma += LUMA[c] * given(c, stops);
            return (float) luma;
        }

        private boolean covers(int x, int y) {
            return x >= left && x < right && y >= 6 && y < 12;
        }

        private LightAround picture(float layer) {
            float[] light = new float[PIXELS];
            for (int i = 0; i < PIXELS; i++) light[i] = covers(i % WIDTH, i / WIDTH) ? layer : sky;
            return new LightAround(light);
        }

        /** What comes through there, with what lies over it. */
        private double through(LightAround picture, int x, int y, int channel, double stops) {
            double bloom = picture.mean(x, y, 2) * 0.4 + picture.mean(x, y, 6) * 0.4 + picture.mean(x, y, 20) * 0.2;
            return share * given(channel, stops) + (1 - share) * bloom;
        }

        /** As {@code tone_outcome.fsh} has it. */
        private float[] report(double stops) {
            float[] pixels = new float[PIXELS * 4];
            var pictures = new LightAround[3];
            for (int c = 0; c < 3; c++) pictures[c] = picture((float) given(c, stops));
            float strongest = Math.max(meant[0], Math.max(meant[1], meant[2]));
            boolean tells = strongest >= 0.15f && strongest <= 0.85f;
            for (int i = 0; i < PIXELS; i++) {
                int x = i % WIDTH, y = i / WIDTH;
                if (!covers(x, y)) continue;
                double same = 0, all = 0;
                for (int c = 0; c < 3; c++) {
                    double seen = light(Math.min(shown(through(pictures[c], x, y, c, stops)), 240 / 255.0));
                    same += given(c, stops) * seen / share;
                    all += given(c, stops) * given(c, stops);
                }
                pixels[i * 4] = tells ? (float) (same / all) : 0;
                pixels[i * 4 + 1] = tells ? 1 : 0;
                pixels[i * 4 + 2] = 1;
                pixels[i * 4 + 3] = luma(stops);
            }
            return pixels;
        }

        /** How much less light the layer gets in the end. */
        private float settle() {
            var veil = new Veil();
            for (int i = 0; i < 60; i++) {
                float stops = veil.stops();
                veil.cameOut(Outcome.stops(report(stops), 1, picture(luma(stops))), stops, 0.5f, i * 100L);
            }
            return veil.stops();
        }

        /** By how much the middle is off what was meant. */
        private double off(double stops, int channel) {
            var picture = picture((float) given(channel, stops));
            return shown(through(picture, (left + right) / 2, 9, channel, stops)) - meant[channel];
        }
    }

    @Test
    void aLayerBehindMoreThanThePatchesGetsAllTheLightTheyNeed() {
        // it needs more still, but by how much is not known where they are
        var veil = new Veil();
        veil.cameOut(3, 0, 1, 0);
        for (int i = 0; i < 20; i++) veil.cameOut(stops(new Group(100, 0.05f, 1)), veil.stops(), 1, 100);
        assertEquals(0, veil.stops());
    }

    @Test
    void aLargeLayerBeforeADarkSkyEndsUpAsItWasMeant() {
        for (float strongest : new float[]{0.6f, 0.85f}) {
            for (float share : new float[]{0.15f, 0.1f, 0.02f}) {
                var scene = new Scene(share, 0.001f, new float[]{strongest, 0.3f, 0.2f}, 8, 24);
                assertTrue(scene.off(0, 0) > 0.03, share + ": " + scene.off(0, 0));
                float stops = scene.settle();
                for (int c = 0; c < 3; c++) assertEquals(0, scene.off(stops, c), 0.08, share + " at " + stops);
            }
        }
    }

    @Test
    void theLightOfABrightSkyDimsNoLayer() {
        // red, and small: what is laid over it is grey and from all around
        var scene = new Scene(0.7f, 0.3f, new float[]{0.8f, 0.1f, 0.1f}, 15, 17);
        assertTrue(scene.off(0, 1) > 0.1, "there is a haze: " + scene.off(0, 1));
        assertEquals(0, scene.settle());
    }

    @Test
    void aLayerDarkerThanTheHazeBeforeItDoesNotFade() {
        // no less light could make it as dark as it was meant
        var scene = new Scene(0.5f, 4, new float[]{0.4f, 0.3f, 0.3f}, 12, 20);
        assertTrue(scene.off(8, 0) > 0.1);
        assertTrue(scene.settle() < 1, "by " + scene.settle());
    }
}
