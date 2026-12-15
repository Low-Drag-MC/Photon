package com.lowdragmc.photon.client.compat.iris;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

class CompositeCutProbeTest {

    @Test
    void wholeTexture() {
        assertArrayEquals(new int[]{0, 0, 1920, 1080}, CompositeCutProbe.pixelRect(0, 0, 1, 1, 1920, 1080));
    }

    @Test
    void exactEdgesDoNotSpillIntoTheNextPixel() {
        assertArrayEquals(new int[]{480, 270, 960, 540},
                CompositeCutProbe.pixelRect(0.25f, 0.25f, 0.75f, 0.75f, 1920, 1080));
        assertArrayEquals(new int[]{0, 0, 1, 1},
                CompositeCutProbe.pixelRect(0, 0, 1f / 1920, 1f / 1080, 1920, 1080));
    }

    @Test
    void partiallyCoveredPixelsAreIncluded() {
        assertArrayEquals(new int[]{1, 1, 2, 2}, CompositeCutProbe.pixelRect(0.15f, 0.15f, 0.25f, 0.25f, 10, 10));
    }

    @Test
    void degenerateAndInvertedRectsStillCoverOnePixel() {
        assertArrayEquals(new int[]{5, 5, 1, 1}, CompositeCutProbe.pixelRect(0.5f, 0.5f, 0.5f, 0.5f, 10, 10));
        assertArrayEquals(new int[]{2, 2, 6, 6}, CompositeCutProbe.pixelRect(0.8f, 0.8f, 0.2f, 0.2f, 10, 10));
    }

    @Test
    void outOfRangeIsClamped() {
        assertArrayEquals(new int[]{0, 0, 10, 10}, CompositeCutProbe.pixelRect(-1, -1, 2, 2, 10, 10));
        assertArrayEquals(new int[]{9, 9, 1, 1}, CompositeCutProbe.pixelRect(1, 1, 1, 1, 10, 10));
    }
}
