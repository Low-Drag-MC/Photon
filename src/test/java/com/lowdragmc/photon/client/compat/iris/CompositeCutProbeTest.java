package com.lowdragmc.photon.client.compat.iris;

import net.neoforged.fml.loading.LoadingModList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompositeCutProbeTest {

    private static final CompositeCutProbe.Marker MARKER =
            CompositeCutProbe.Marker.rgb("composite5", 0, 1, 0, 1, 0, 0, 1, 1);

    /** The probe logs the pack's name, and the Iris bridge asks the loader for its mods. */
    @BeforeAll
    static void loadNoMods() {
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
    }

    @AfterEach
    void dropRequests() {
        CompositeCutProbe.disarmAll();
        CompositeCutProbe.endFrame(false, false, true);
    }

    @Test
    void requestsForAPassThatDoesNotRunExpire() {
        CompositeCutProbe.arm(MARKER, 2);
        var read = CompositeCutProbe.readback("composite5", 0, 0, 0, 1, 1, 2);
        for (int i = 0; i < 2; i++) {
            assertTrue(CompositeCutProbe.isArmed());
            assertFalse(CompositeCutProbe.onCut("composite"));
            CompositeCutProbe.endFrame(true, true, true);
        }
        assertFalse(CompositeCutProbe.isArmed());
        assertEquals("pass did not run", read.join().problem());
    }

    @Test
    void requestsExpireWhenNoCutEverComes() {
        CompositeCutProbe.arm(MARKER, 0);
        var read = CompositeCutProbe.readback("composite5", 0, 0, 0, 1, 1);
        for (int i = 0; i < 2 * CompositeCutProbe.MAX_FRAMES_WITHOUT_CUT; i++) {
            CompositeCutProbe.endFrame(true, false, false);
        }
        assertTrue(CompositeCutProbe.isArmed(), "frames without a world do not count");
        for (int i = 0; i < CompositeCutProbe.MAX_FRAMES_WITHOUT_CUT; i++) {
            assertTrue(CompositeCutProbe.isArmed());
            CompositeCutProbe.endFrame(true, false, true);
        }
        assertFalse(CompositeCutProbe.isArmed());
        assertEquals("the hook did not fire", read.join().problem());
    }

    @Test
    void requestsAreDroppedWithoutAPack() {
        CompositeCutProbe.arm(MARKER, 0);
        var read = CompositeCutProbe.readback("composite5", 0, 0, 0, 1, 1);
        CompositeCutProbe.endFrame(false, false, true);
        assertFalse(CompositeCutProbe.isArmed());
        assertEquals("no shader pack in use", read.join().problem());
    }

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
