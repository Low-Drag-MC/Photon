package com.lowdragmc.photon.client.compat.iris;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class PackChainTest {

    private static final Set<Integer> A = Set.of(0);
    private static final Set<Integer> B = Set.of(0, 3);
    private static final Set<Integer> FINAL = Set.of(3);

    @Test
    void drawingPassesReadTheirOwnSnapshot() {
        assertEquals(A, PackChain.readsFromAltAt(List.of(A, B), 0, FINAL));
        assertEquals(B, PackChain.readsFromAltAt(List.of(A, B), 1, FINAL));
    }

    @Test
    void computeOnlySlotsReadWhatTheNextDrawingPassReads() {
        var recorded = Arrays.asList(A, null, null, B);
        assertEquals(B, PackChain.readsFromAltAt(recorded, 1, FINAL));
        assertEquals(B, PackChain.readsFromAltAt(recorded, 2, FINAL));
    }

    @Test
    void trailingComputeOnlySlotsReadWhatTheFinalPassReads() {
        var recorded = Arrays.asList(A, null);
        assertEquals(FINAL, PackChain.readsFromAltAt(recorded, 1, FINAL));
        assertNull(PackChain.readsFromAltAt(recorded, 1, null));
    }
}
