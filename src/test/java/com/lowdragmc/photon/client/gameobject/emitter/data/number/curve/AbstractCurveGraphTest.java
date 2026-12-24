package com.lowdragmc.photon.client.gameobject.emitter.data.number.curve;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AbstractCurveGraphTest {

    @Test
    void theLowerBoundWinsWhereTheBoundsCross() {
        assertEquals(0.5f, AbstractCurveGraph.clamp(0.5f, 0, 1));
        assertEquals(0f, AbstractCurveGraph.clamp(-1, 0, 1));
        assertEquals(1f, AbstractCurveGraph.clamp(2, 0, 1));
        assertEquals(0.6f, AbstractCurveGraph.clamp(0.5f, 0.6f, 0.4f));
        assertEquals(0.6f, AbstractCurveGraph.clamp(1, 0.6f, 0.4f));
    }
}
