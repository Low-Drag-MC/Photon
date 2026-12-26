package com.lowdragmc.photon.client.compat.iris.cut;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TakeoverTest {
    private static final float BETWEEN = (Takeover.MUCH + Takeover.LESS) / 2;
    private static final long LONG = 10 * Takeover.FADE_MILLIS;

    private final Takeover takeover = new Takeover();
    private long now = 1_000_000;

    /** Small pictures of layers that cover this much of their cells, one layer after the other. */
    private static float[] small(float[]... layers) {
        int cells = CutLayer.GLOW_WIDTH * CutLayer.GLOW_HEIGHT;
        float[] pixels = new float[cells * 4 * layers.length];
        for (int layer = 0; layer < layers.length; layer++) {
            for (int cell = 0; cell < cells; cell++) {
                pixels[(layer * cells + cell) * 4 + 3] = layers[layer][cell % layers[layer].length];
            }
        }
        return pixels;
    }

    private float shareAfter(long millis) {
        return takeover.share(now += millis);
    }

    @Test
    void whatLiesOverEachOtherCoversTheSameOnlyOnce() {
        assertEquals(0, CutLayer.covered(small(new float[]{0})), 1e-6);
        assertEquals(1, CutLayer.covered(small(new float[]{1})), 1e-6);
        assertEquals(0.75f, CutLayer.covered(small(new float[]{0.5f}, new float[]{0.5f})), 1e-6);
        assertEquals(1, CutLayer.covered(small(new float[]{1, 0}, new float[]{0, 1})), 1e-6);
        assertEquals(0.5f, CutLayer.covered(small(new float[]{1, 0}, new float[]{1, 0})), 1e-6);
        assertEquals(1, CutLayer.covered(small(new float[]{3})), 1e-6);
    }

    @Test
    void untilItIsKnownAllIsOverTheFrame() {
        assertEquals(1, shareAfter(0));
        assertEquals(1, shareAfter(LONG));
        takeover.look(BETWEEN);
        assertEquals(0, shareAfter(LONG));
        takeover.forget();
        assertEquals(1, shareAfter(1));
    }

    @Test
    void aLittleMoreOrLessAtTheEdgeChangesNothing() {
        takeover.nothing(now);
        takeover.look(BETWEEN);
        assertEquals(0, shareAfter(LONG));
        takeover.look(Takeover.MUCH);
        assertEquals(1, shareAfter(LONG));
        takeover.look(BETWEEN);
        assertEquals(1, shareAfter(LONG));
        takeover.look(Takeover.LESS - 0.01f);
        assertEquals(0, shareAfter(LONG));
    }

    @Test
    void oneFadesIntoTheOther() {
        takeover.nothing(now);
        shareAfter(0);
        assertFalse(takeover.isFading());
        takeover.look(1);
        assertEquals(0.25f, shareAfter(Takeover.FADE_MILLIS / 4), 1e-6);
        assertTrue(takeover.isFading());
        assertEquals(0.5f, shareAfter(Takeover.FADE_MILLIS / 4), 1e-6);
        takeover.look(0);
        assertEquals(0.25f, shareAfter(Takeover.FADE_MILLIS / 4), 1e-6);
        assertEquals(0, shareAfter(Takeover.FADE_MILLIS));
        assertFalse(takeover.isFading());
    }

    @Test
    void aFrameWithoutThemChangesNothing() {
        takeover.nothing(now);
        shareAfter(0);
        takeover.look(1);
        assertEquals(0.25f, shareAfter(Takeover.FADE_MILLIS / 4), 1e-6);
        takeover.nothing(now + ExposureGuard.GAP_MS / 2);
        assertTrue(takeover.isFading());
        assertEquals(0.5f, shareAfter(Takeover.FADE_MILLIS / 4), 1e-6);
    }

    @Test
    void whatIsNewAfterThereWasNothingDoesNotFadeIn() {
        takeover.look(1);
        assertEquals(1, shareAfter(LONG));
        takeover.nothing(now += ExposureGuard.GAP_MS);
        assertEquals(0, shareAfter(1));
        // so many frames until it is known how much the first of it covers
        assertEquals(0, shareAfter(LONG));
    }
}
