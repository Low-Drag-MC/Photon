package com.lowdragmc.photon.client.compat.iris.cut;

import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Random;
import java.util.function.DoubleUnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DistanceFadeTest {
    private static final DoubleUnaryOperator REINHARD = x -> Math.pow(x / (1 + x), 1 / 2.2);
    /** In stops: none up to some way off, then ever more, most in the sky. */
    private static final double[] FOG = new double[DistanceFade.DISTANCES];

    static {
        for (int i = 0; i < FOG.length; i++) FOG[i] = Math.log(1 + 8 * Math.pow(1 - Math.exp(-0.02 * Math.pow(2, 2 + i * 0.5)), 4)) / Math.log(2);
    }

    /** @param haze that the pack adds to all of it, in the light of the scene */
    private static float[] patches(DoubleUnaryOperator curve, double[] stops, double haze, double noise) {
        var random = new Random(3);
        float[] pixels = new float[TonePatches.COUNT * 4];
        for (int i = 0; i < DistanceFade.DISTANCES * DistanceFade.GREYS; i++) {
            double grey = ToneCurve.DARKEST + (ToneCurve.BRIGHTEST - ToneCurve.DARKEST) * (i % DistanceFade.GREYS) / (DistanceFade.GREYS - 1.0);
            double shown = curve.applyAsDouble(Math.pow(2, grey - stops[i / DistanceFade.GREYS]) + haze) + random.nextGaussian() * noise;
            for (int c = 0; c < 3; c++) pixels[i * 4 + c] = (float) shown;
        }
        return pixels;
    }

    /** For a pack whose depth is at hand. */
    private static DistanceFade fade() {
        var fade = new DistanceFade();
        fade.at(1, new Matrix4f());
        return fade;
    }

    private static void assertFinds(double[] stops, DistanceFade fade, double tolerance) {
        for (int i = 0; i < stops.length; i++) assertEquals(stops[i] - stops[0], fade.stops(i), tolerance, "distance " + i);
    }

    @Test
    void theShaderHasTheSameDistances() throws IOException {
        try (var in = DistanceFadeTest.class.getResourceAsStream("/assets/photon/shaders/include/pack_distance.glsl")) {
            var glsl = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(glsl.contains("DISTANCES = " + DistanceFade.DISTANCES + ";"));
            assertTrue(glsl.contains("NEAREST = " + DistanceFade.NEAREST + ";"));
            assertTrue(glsl.contains("FARTHEST = " + DistanceFade.FARTHEST + ";"));
        }
    }

    @Test
    void whatIsTakenOffByDistanceIsFound() {
        var fade = fade();
        assertTrue(fade.mayMatter());
        fade.look(patches(REINHARD, FOG, 0, 0));
        assertTrue(fade.isSettled());
        assertTrue(fade.matters());
        assertFinds(FOG, fade, 0.03);
    }

    @Test
    void alsoWithBloomOverItAndNoise() {
        var fade = fade();
        fade.look(patches(REINHARD, FOG, 0.02, 0.006));
        assertFinds(FOG, fade, 0.15);
    }

    @Test
    void aPackThatOnlyReadsTheDepthIsLeftAlone() {
        var fade = fade();
        for (int i = 0; i < 20; i++) fade.look(patches(REINHARD, new double[DistanceFade.DISTANCES], 0.02, 0.004));
        assertTrue(fade.isSettled());
        assertFalse(fade.matters());
        assertFalse(fade.mayMatter());
    }

    @Test
    void whereTheDepthsAreNotKnownItCannotBeTakenIntoAccount() {
        var fade = new DistanceFade();
        fade.look(patches(REINHARD, FOG, 0, 0));
        assertFalse(fade.matters());
        assertTrue(fade.mayMatter());
    }

    @Test
    void aRowThatCannotBeReadIsLikeTheNearerOne() {
        float[] pixels = patches(REINHARD, FOG, 0, 0);
        int bent = 12;
        for (int i = bent * DistanceFade.GREYS * 4; i < (bent + 1) * DistanceFade.GREYS * 4; i++) pixels[i] = Float.NaN;
        var fade = fade();
        fade.look(pixels);
        assertEquals(FOG[bent - 1] - FOG[0], fade.stops(bent), 0.03);
        assertEquals(FOG[bent + 1] - FOG[0], fade.stops(bent + 1), 0.03);
        fade.look(patches(REINHARD, FOG, 0, 0));
        assertFinds(FOG, fade, 0.03);
        // and as it was once it could be
        fade.look(pixels);
        assertFinds(FOG, fade, 0.03);
    }

    @Test
    void itFollowsTheWeather() {
        var fade = fade();
        fade.look(patches(REINHARD, FOG, 0, 0));
        for (int i = 0; i < 12; i++) fade.look(patches(REINHARD, new double[DistanceFade.DISTANCES], 0, 0));
        assertFalse(fade.matters());
        for (int i = 0; i < 12; i++) fade.look(patches(REINHARD, FOG, 0, 0));
        assertFinds(FOG, fade, 0.03);
    }

    /** Every so many blocks take off as many stops again. */
    private static double[] rain(double stopsAtTheSky) {
        double[] stops = new double[DistanceFade.DISTANCES];
        for (int i = 0; i < stops.length; i++) stops[i] = stopsAtTheSky * Math.pow(2, Math.min(i, DistanceFade.DISTANCES - 2) * 0.5 - 8.5);
        return stops;
    }

    @Test
    void rainBeforeTheSkyIsFoundThroughItsGrain() {
        var fade = fade();
        for (int i = 1; i <= 24; i++) {
            fade.look(patches(REINHARD, rain(i / 2.0), 0.001, 0.02));
            assertEquals(i / 2.0, fade.stops(DistanceFade.DISTANCES - 1), 0.8);
        }
    }

    @Test
    void nothingComesThroughARainThatIsTooThick() {
        var fade = fade();
        fade.look(patches(REINHARD, FOG, 0, 0));
        assertFalse(fade.isThick(), "taken back only");
        for (int i = 0; i < 8; i++) fade.look(patches(REINHARD, rain(4.5), 0, 0));
        assertFalse(fade.isThick());
        for (int i = 0; i < 8; i++) fade.look(patches(REINHARD, rain(6), 0, 0));
        assertTrue(fade.isThick());
        // so far off that no grey shows there
        for (int i = 0; i < 8; i++) fade.look(patches(REINHARD, rain(40), 0, 0));
        assertTrue(fade.isThick());
        for (int i = 0; i < 8; i++) fade.look(patches(REINHARD, rain(4.5), 0, 0));
        assertTrue(fade.isThick(), "not in and out");
        for (int i = 0; i < 8; i++) fade.look(patches(REINHARD, rain(3), 0, 0));
        assertFalse(fade.isThick());
        fade.look(patches(REINHARD, rain(12), 0, 0));
        fade.forget();
        assertFalse(fade.isThick());
    }

    @Test
    void aBentOrBlackPictureSaysNothing() {
        var random = new Random(8);
        float[] bent = new float[TonePatches.COUNT * 4];
        for (int i = 0; i < bent.length; i++) bent[i] = random.nextFloat();
        var fade = fade();
        fade.look(bent);
        fade.look(new float[TonePatches.COUNT * 4]);
        assertFalse(fade.isSettled());
        fade.look(patches(REINHARD, FOG, 0, 0));
        fade.look(bent);
        assertFinds(FOG, fade, 0.03);
    }

    @Test
    void itIsNotWaitedForForever() {
        var fade = fade();
        for (int i = 0; i < 20; i++) fade.look(new float[TonePatches.COUNT * 4]);
        assertTrue(fade.isSettled());
        assertFalse(fade.mayMatter());
    }
}
