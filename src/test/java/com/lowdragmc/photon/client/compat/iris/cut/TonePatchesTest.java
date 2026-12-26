package com.lowdragmc.photon.client.compat.iris.cut;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TonePatchesTest {

    private static String include() throws IOException {
        return shader("include/pack_tone.glsl");
    }

    private static String shader(String path) throws IOException {
        try (var in = TonePatchesTest.class.getResourceAsStream("/assets/photon/shaders/" + path)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static int number(String source, String pattern) {
        var m = Pattern.compile(pattern).matcher(source);
        assertTrue(m.find(), pattern);
        return Integer.parseInt(m.group(1));
    }

    @Test
    void theShadersHaveTheSameLayout() throws IOException {
        String glsl = include();
        assertEquals(TonePatches.COLUMNS, number(glsl, "PATCH_COLUMNS = (\\d+)"));
        assertEquals(TonePatches.SIZE, TonePatches.COLUMNS * number(glsl, "PATCH_SIZE = (\\d+)"));
        int levels = number(glsl, "TONE_LEVELS = (\\d+)");
        assertEquals(ToneTable.COLOURS, levels * levels * levels);
        assertEquals(ToneTable.GOALS, number(glsl, "TONE_GOALS = (\\d+)"));
        assertEquals(ToneTable.TURNS, number(shader("core/tone_invert.fsh"), "TURNS = (\\d+)"));
        String gather = shader("core/tone_gather.fsh");
        assertEquals(ToneScale.STEPS, number(gather, "SCALE_STEPS = (\\d+)"));
        assertTrue(gather.contains("SCALE_DARKEST = " + ToneCurve.DARKEST));
        assertTrue(gather.contains("SCALE_BRIGHTEST = " + ToneCurve.BRIGHTEST));
    }

    @Test
    void everyPatchHasACellOfItsOwnFarFromTheNext() throws IOException {
        String glsl = include();
        int there = number(glsl, "index \\* (\\d+)"), back = number(glsl, "cell \\* (\\d+)");
        for (int i = 0; i < TonePatches.COUNT; i++) {
            int cell = i * there % TonePatches.COUNT, next = (i + 1) * there % TonePatches.COUNT;
            assertEquals(i, cell * back % TonePatches.COUNT);
            if (i + 1 == TonePatches.COUNT) continue;
            int dx = cell % TonePatches.COLUMNS - next % TonePatches.COLUMNS, dy = cell / TonePatches.COLUMNS - next / TonePatches.COLUMNS;
            assertTrue(Math.hypot(dx, dy) > 8, "patches " + i + " and " + (i + 1) + " are neighbours");
        }
    }

    @Test
    void theMarksLieApartAndNextToSomethingBlack() throws IOException {
        String glsl = include();
        int there = number(glsl, "index \\* (\\d+)"), marks = number(glsl, "PATCH_MARKS = (\\d+)");
        var cells = IntStream.range(0, marks).map(i -> i * there % TonePatches.COUNT).boxed().toList();
        for (int cell : cells) {
            int column = cell % TonePatches.COLUMNS, row = cell / TonePatches.COLUMNS;
            for (int other : cells) {
                int dx = other % TonePatches.COLUMNS - column, dy = other / TonePatches.COLUMNS - row;
                assertTrue(other == cell || Math.hypot(dx, dy) > 3, cell + " and " + other + " are neighbours");
            }
        }
    }

    /** One square after the other, each of {@code every}: the green of patch i is that of i modulo their number. */
    private static float[] squares(float[]... every) {
        float[] pixels = new float[TonePatches.COUNT * 4 * every.length];
        for (int i = 0; i < TonePatches.COUNT * every.length; i++) {
            float[] greens = every[i / TonePatches.COUNT];
            pixels[i * 4 + 1] = greens[i % TonePatches.COUNT % greens.length];
        }
        return pixels;
    }

    @Test
    void comparisonsLookAtTheMiddlePatch() {
        float[] pixels = squares(new float[]{0.5f}, new float[]{40, 0.4f, 0.4f});
        assertEquals(0.5, TonePatches.brightness(pixels, 0), 1e-6);
        // what is brighter than the screen can show is white
        assertEquals(1, TonePatches.brightness(pixels, TonePatches.COUNT), 1e-6);
        assertEquals(0.1, TonePatches.difference(pixels, 0, TonePatches.COUNT), 1e-6);
    }

    @Test
    void whatIsBlackIsNotCompared() {
        float[] pixels = squares(new float[]{0.6f, 0.05f, 0.05f}, new float[]{0.2f, 0.05f, 0.05f});
        assertEquals(0.4, TonePatches.difference(pixels, 0, TonePatches.COUNT), 1e-6);
        assertEquals(0, TonePatches.difference(squares(new float[]{Float.NaN}, new float[]{0}), 0, TonePatches.COUNT));
    }
}
