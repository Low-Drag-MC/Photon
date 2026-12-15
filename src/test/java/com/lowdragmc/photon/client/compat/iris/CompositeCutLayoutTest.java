package com.lowdragmc.photon.client.compat.iris;

import org.junit.jupiter.api.Test;
import org.lwjgl.opengl.GL30;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompositeCutLayoutTest {

    private static final Set<Integer> A = Set.of(0);
    private static final Set<Integer> B = Set.of(0, 3);
    private static final Set<Integer> FINAL = Set.of(3);

    @Test
    void drawingPassesReadTheirOwnSnapshot() {
        assertEquals(A, CompositeCutLayout.readsFromAltAt(List.of(A, B), 0, FINAL));
        assertEquals(B, CompositeCutLayout.readsFromAltAt(List.of(A, B), 1, FINAL));
    }

    @Test
    void computeOnlySlotsReadWhatTheNextDrawingPassReads() {
        var declared = Arrays.asList(A, null, null, B);
        assertEquals(B, CompositeCutLayout.readsFromAltAt(declared, 1, FINAL));
        assertEquals(B, CompositeCutLayout.readsFromAltAt(declared, 2, FINAL));
    }

    @Test
    void trailingComputeOnlySlotsReadWhatTheFinalPassReads() {
        var declared = Arrays.asList(A, null);
        assertEquals(FINAL, CompositeCutLayout.readsFromAltAt(declared, 1, FINAL));
        assertNull(CompositeCutLayout.readsFromAltAt(declared, 1, null));
    }

    @Test
    void resolvePicksTheHalfThePassReads() {
        var layout = layout();
        var fromMain = layout.resolve("composite", 0);
        assertEquals(10, fromMain.texture());
        assertFalse(fromMain.alt());
        var fromAlt = layout.resolve("composite1", 0);
        assertEquals(11, fromAlt.texture());
        assertTrue(fromAlt.alt());
        assertEquals(GL30.GL_RGBA16F, fromAlt.internalFormat());
        assertEquals(960, fromAlt.width());
    }

    @Test
    void resolveIsNullWhenAnythingIsUnknown() {
        var layout = layout();
        assertNull(layout.resolve("composite9", 0), "a pass the pack does not have");
        assertNull(layout.resolve("composite", 1), "a target the pack never created");
        assertNull(layout.resolve("composite", 16), "out of range");
        assertNull(layout.resolve(CompositeCuts.FINAL, 0), "the final read set was not captured");
    }

    @Test
    void jsonListsPassesInOrderWithSortedSets() {
        var json = layout().toJson();
        var passes = json.getAsJsonArray("passes");
        assertEquals(3, passes.size());
        assertEquals("composite", passes.get(0).getAsJsonObject().get("name").getAsString());
        assertEquals("[0,2]", passes.get(1).getAsJsonObject().get("readsFromAlt").toString());
        assertTrue(passes.get(2).getAsJsonObject().get("readsFromAlt").isJsonNull());
        assertEquals("RGBA16F", json.getAsJsonArray("colortex").get(0).getAsJsonObject().get("format").getAsString());
        assertEquals("[5,6,7]", json.getAsJsonArray("depthtex").toString());
    }

    private static CompositeCutLayout layout() {
        var targets = List.of(
                new CompositeCutLayout.Target(0, 10, 11, GL30.GL_RGBA16F, 960, 540, false),
                new CompositeCutLayout.Target(1, 0, 0, 0, 0, 0, false),
                new CompositeCutLayout.Target(2, 20, 21, GL30.GL_R11F_G11F_B10F, 1920, 1080, false));
        var passes = List.of(
                new CompositeCutLayout.Pass("composite", 0, false, Set.of(), Set.of(0)),
                new CompositeCutLayout.Pass("composite1", 1, false, Set.of(2, 0), Set.of(0, 2)),
                new CompositeCutLayout.Pass(CompositeCuts.FINAL, -1, false, null, null));
        return new CompositeCutLayout("test", 1920, 1080, targets, 5, 6, 7, passes, true,
                List.of("composite", "composite1", CompositeCuts.FINAL));
    }
}
