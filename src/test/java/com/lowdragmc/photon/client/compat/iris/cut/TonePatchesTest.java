package com.lowdragmc.photon.client.compat.iris.cut;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TonePatchesTest {

    private static String include() throws IOException {
        try (var in = TonePatchesTest.class.getResourceAsStream("/assets/photon/shaders/include/pack_tone.glsl")) {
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
    void comparisonsLookAtTheMiddlePatch() {
        float[] pixels = new float[TonePatches.COUNT * 8];
        for (int i = 0; i < TonePatches.COUNT; i++) {
            pixels[i * 4 + 1] = 0.5f;
            pixels[(TonePatches.COUNT + i) * 4 + 1] = i % 3 == 0 ? 40 : 0.4f;
        }
        assertEquals(0.5, TonePatches.medianBrightness(pixels, 0), 1e-6);
        assertEquals(0.4, TonePatches.medianBrightness(pixels, TonePatches.COUNT), 1e-6);
        // and what is brighter than the screen can show is white
        assertEquals(0.1, TonePatches.medianDifference(pixels, 0, TonePatches.COUNT), 1e-6);
    }
}
