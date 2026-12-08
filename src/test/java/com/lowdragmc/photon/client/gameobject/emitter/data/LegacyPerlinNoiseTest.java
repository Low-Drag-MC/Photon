package com.lowdragmc.photon.client.gameobject.emitter.data;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LegacyPerlinNoiseTest {
    /** seed, input, then the raw bits LDLib2 2.2.45's PerlinNoise gave for noise(x), noise(x, x) and noise(x, x, x). */
    private static final Object[][] SHIPPED = {
            {-312.53125, 0.0, 0xBFACB3F246760260L, 0xBFACB3F246760260L, 0xBFACB3F246760260L},
            {0.0, 13.375, 0x3FC0C7A635018DE7L, 0xBFC193AFD4A3A5E4L, 0xBFB225747D2281B0L},
            {47.880859375, 517.25, 0x3FC66E682549C6A1L, 0xBFD6E64C57F6697CL, 0x3FCB0FEA7A256C12L},
            {201.0, 1033.0625, 0xBFCF4810C586BAF9L, 0x3F9DE983F29B288FL, 0x3FCA27CB2096AD10L},
    };

    @Test
    void matchesWhatOldEffectsWereMadeWith() {
        for (var row : SHIPPED) {
            double seed = (double) row[0], input = (double) row[1];
            for (int dimensions = 1; dimensions <= 3; dimensions++) {
                long expected = (long) row[1 + dimensions];
                long actual = Double.doubleToRawLongBits(LegacyPerlinNoise.noise(dimensions, seed, input));
                assertEquals(expected, actual, "seed %s, input %s, %dD".formatted(seed, input, dimensions));
            }
        }
    }
}
