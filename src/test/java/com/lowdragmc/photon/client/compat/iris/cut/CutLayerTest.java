package com.lowdragmc.photon.client.compat.iris.cut;

import com.lowdragmc.photon.client.compat.iris.PackScene;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CutLayerTest {

    /** Small pictures of {@code layers} layers, the first {@code lit} pixels of which are this bright. */
    private static float[] small(int layers, int lit, float brightness) {
        float[] pixels = new float[CutLayer.GLOW_WIDTH * CutLayer.GLOW_HEIGHT * 4 * layers];
        for (int i = 0; i < lit * 4; i++) pixels[i] = brightness;
        return pixels;
    }

    @Test
    void onlyALotOfLightTakesTheExposureAwayFromTheScene() {
        int all = CutLayer.GLOW_WIDTH * CutLayer.GLOW_HEIGHT;
        assertEquals(1, CutLayer.exposureLeft(small(1, 0, 0)));
        assertEquals(1, CutLayer.exposureLeft(small(1, all / 40, 1)));
        assertEquals(0, CutLayer.exposureLeft(small(1, all, 1)));
        assertEquals(0, CutLayer.exposureLeft(small(1, all / 40, 8)));
        float some = CutLayer.exposureLeft(small(1, all / 14, 1));
        assertTrue(some > 0 && some < 1, "" + some);
        // two layers add up
        assertEquals(0, CutLayer.exposureLeft(small(2, all / 5, 1)));
    }

    @Test
    void layersComeOutInTheirOrderAndOnlyOnce() {
        PackScene.submit(3, 30, PackScene.LayerAlpha.COVERAGE, () -> {
        });
        PackScene.submit(-1, 10, PackScene.LayerAlpha.SEEN_THROUGH, () -> {
        });
        PackScene.submit(3, 31, PackScene.LayerAlpha.COVERAGE, () -> {
        });
        assertEquals(List.of(10, 30, 31), PackScene.takeLayers().stream().map(PackScene.Layer::colorTexture).toList());
        assertTrue(PackScene.takeLayers().isEmpty());
    }
}
