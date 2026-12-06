package com.lowdragmc.photon.client.gameobject.emitter.data.shape;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ShapeArcModeTest {

    @Test
    void burstSpreadOpenArcReachesBothEndpoints() {
        int count = 5;
        for (int i = 0; i < count; i++) {
            float u = ShapeArcMode.BurstSpread.sample(0f, 1f, 0f, i, count, 0.0, false);
            assertEquals(i / (float) (count - 1), u, 1e-6f);
        }
        // single-particle burst does not divide by zero
        assertEquals(0f, ShapeArcMode.BurstSpread.sample(0f, 1f, 0f, 0, 1, 0.0, false), 1e-6f);
    }

    @Test
    void burstSpreadClosedArcDoesNotOverlapSeam() {
        int count = 4;
        for (int i = 0; i < count; i++) {
            float u = ShapeArcMode.BurstSpread.sample(0f, 1f, 0f, i, count, 0.0, true);
            assertEquals(i / (float) count, u, 1e-6f);
        }
    }

    @Test
    void loopAndPingPongAdvanceSmoothlyWithFractionalEmitterAge() {
        float speed = 2f; // 2 cycles/sec = 0.1 cycles/tick
        float loopHalfTick = ShapeArcMode.Loop.sample(0f, speed, 0.5f, 0, 1, 0.0, true);
        float loopOneTick = ShapeArcMode.Loop.sample(0f, speed, 1.0f, 0, 1, 0.0, true);
        assertEquals(0.05f, loopHalfTick, 1e-6f);
        assertEquals(0.10f, loopOneTick, 1e-6f);

        float pingHalf = ShapeArcMode.PingPong.sample(0f, speed, 15.5f, 0, 1, 0.0, false);
        // 15.5 * 0.1 = 1.55 cycles -> on the returning leg: 2 - 1.55 = 0.45
        assertEquals(0.45f, pingHalf, 1e-5f);
    }
}
