package com.lowdragmc.photon.client.gameobject.emitter.data.number.color;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class ColorBytesTest {

    @Test
    void everyByteSurvivesFloatNoiseJustUnderIt() {
        for (int k = 0; k < 256; k++) {
            float value = k / 255f;
            assertEquals(k, ColorBytes.channel(value), "k/255 for " + k);
            assertEquals(k, ColorBytes.vertex(value), "vertex k/255 for " + k);
            float under = value;
            for (int ulp = 0; ulp < 8 && k > 0; ulp++) under = Math.nextDown(under);
            if (k > 0) assertEquals(k, ColorBytes.channel(under), "8 ulps under k/255 for " + k);
        }
    }

    @Test
    void otherwiseItTruncatesAsVanillaDoes() {
        var random = new Random(7);
        int differ = 0;
        for (int i = 0; i < 1_000_000; i++) {
            float value = random.nextFloat();
            int vanilla = (int) (value * 255f);
            int ours = ColorBytes.channel(value);
            if (ours != vanilla) {
                differ++;
                assertEquals(vanilla + 1, ours, "only ever the step above, at " + value);
                assertTrue(value * 255f > ours - 0x1p-9f, "only a hair under that step, at " + value);
            }
        }
        assertTrue(differ < 2_000, "about a thousandth of values move up a step: " + differ);
        assertEquals(127, ColorBytes.channel(0.5f), "a half step still truncates");
        assertEquals(254, ColorBytes.channel(254.998f / 255f), "just outside the noise still truncates");
    }

    @Test
    void vertexColoursClampToTheByte() {
        assertEquals(255, ColorBytes.vertex(1.5f));
        assertEquals(255, ColorBytes.vertex(Float.POSITIVE_INFINITY));
        assertEquals(0, ColorBytes.vertex(-0.2f));
        assertEquals(0, ColorBytes.vertex(Float.NaN));
        assertEquals(0, ColorBytes.channel(Float.NaN));
        assertEquals((int) (-0.3f * 255f), ColorBytes.channel(-0.3f), "a negative channel packs as it did");
    }

    @Test
    void argbPacksTheChannels() {
        assertEquals(0x80FF3300, ColorBytes.argb(128 / 255f, 1f, 0.2f, 0f));
        assertEquals(0xFFFFFFFF, ColorBytes.argb(2f, 2f, 2f, 2f), "over-bright channels clamp as ColorUtils.color does");
    }
}
