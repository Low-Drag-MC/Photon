package com.lowdragmc.photon.client.gameobject.particle;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TrailHistoryWindowTest {

    @Test
    void risingLifetimeWindowRevealsEarlierHistoryNonDestructively() {
        var history = new TrailHistoryWindow();
        var projected = new TrailParticle.TailArray();

        // Particle moves +1 along X each tick for 10 ticks while window is small (3 ticks)
        // and maxRetention is 20 ticks (from a rising lifetime curve).
        for (int tick = 1; tick <= 10; tick++) {
            history.advance(1f);
            history.record(new Vector3f(tick, 0f, 0f), 0.05f, 3f);
            history.evictOlderThan(20f);
        }

        // At small window (3 ticks): cutoff = 10 - 3 = 7 -> projects x = 7, 8, 9, 10
        history.projectWindow(3f, projected);
        assertEquals(4, projected.size());
        assertEquals(7f, projected.getPosition(0).x, 1e-4f);
        assertEquals(10f, projected.getPosition(projected.size() - 1).x, 1e-4f);

        // Now curve rises to window = 8 ticks: cutoff = 10 - 8 = 2 -> earlier samples 2..6 reappear!
        history.projectWindow(8f, projected);
        assertEquals(9, projected.size());
        assertEquals(2f, projected.getPosition(0).x, 1e-4f);
        assertEquals(10f, projected.getPosition(projected.size() - 1).x, 1e-4f);
    }

    @Test
    void fractionalCutoffInterpolatesExactTailEndpoint() {
        var history = new TrailHistoryWindow();
        var projected = new TrailParticle.TailArray();

        for (int tick = 1; tick <= 5; tick++) {
            history.advance(1f);
            history.record(new Vector3f(tick * 2f, 0f, 0f), 0.01f, 10f);
        }

        // clock = 5, window = 2.5 -> cutoff = 2.5 (halfway between tick 2 at x=4 and tick 3 at x=6)
        history.projectWindow(2.5f, projected);
        assertEquals(4, projected.size());
        assertEquals(5f, projected.getPosition(0).x, 1e-4f);
        assertEquals(0f, projected.getLifeTime(0), 1e-4f);
        assertEquals(6f, projected.getPosition(1).x, 1e-4f);
        assertEquals(0.5f, projected.getLifeTime(1), 1e-4f);
        assertEquals(10f, projected.getPosition(3).x, 1e-4f);
        assertEquals(2.5f, projected.getLifeTime(3), 1e-4f);
    }

    @Test
    void boundedEvictionPreventsGrowthUnderLongCyclicSimulation() {
        var history = new TrailHistoryWindow();
        var projected = new TrailParticle.TailArray();

        // Simulate 10,000 ticks with maxRetention = 40 ticks
        for (int tick = 1; tick <= 10_000; tick++) {
            history.advance(1f);
            history.record(new Vector3f(tick, 0f, 0f), 0.05f, 20f);
            history.evictOlderThan(40f);
        }

        assertTrue(history.size() <= 45, "History should stay bounded near maxRetention (40), got " + history.size());
        history.projectWindow(20f, projected);
        assertEquals(21, projected.size());
        assertEquals(9980f, projected.getPosition(0).x, 1e-4f);
        assertEquals(10_000f, projected.getPosition(projected.size() - 1).x, 1e-4f);
    }

    @Test
    void hardSampleCapEnforcedEvenWithHugeRetention() {
        var history = new TrailHistoryWindow();
        for (int i = 1; i <= TrailHistoryWindow.MAX_SAMPLES + 500; i++) {
            history.advance(0.1f);
            history.record(new Vector3f(i, 0f, 0f), 0f, 100_000f);
            history.evictOlderThan(100_000f);
        }
        assertEquals(TrailHistoryWindow.MAX_SAMPLES, history.size());
    }

    @Test
    void trailFadesOutCleanlyAfterOwnerDies() {
        var history = new TrailHistoryWindow();
        var projected = new TrailParticle.TailArray();

        for (int tick = 1; tick <= 5; tick++) {
            history.advance(1f);
            history.record(new Vector3f(tick, 0f, 0f), 0.01f, 3f);
            history.evictOlderThan(3f);
        }

        // Owner dies at tick 5; advance without recording
        history.advance(2f); // clock = 7, window = 3 -> cutoff = 4 -> samples [4, 5] remain
        history.evictOlderThan(3f);
        history.projectWindow(3f, projected);
        assertEquals(2, projected.size());

        history.advance(2f);
        history.evictOlderThan(3f);
        history.projectWindow(3f, projected);
        assertTrue(projected.isEmpty());
    }

    @Test
    void nonFiniteInputsZeroWindowAndStationarySolePointAreSafe() {
        var history = new TrailHistoryWindow();
        var projected = new TrailParticle.TailArray();

        history.advance(Float.NaN);
        history.advance(-5f);
        assertEquals(0f, history.clock(), 1e-6f);

        history.advance(1f);
        history.record(new Vector3f(Float.NaN, 0f, 0f), 0.1f, 5f);
        assertTrue(history.isEmpty());

        history.record(new Vector3f(1f, 0f, 0f), Float.NaN, 5f);
        assertEquals(1, history.size());

        // Stationary sole point refreshes timestamp in place
        history.advance(2f);
        history.record(new Vector3f(1.01f, 0f, 0f), 0.5f, 5f);
        assertEquals(1, history.size());
        assertEquals(3f, history.sampleTime(0), 1e-6f);

        // NaN/zero window & NaN retention must not stall eviction or throw
        history.projectWindow(0f, projected);
        assertTrue(projected.isEmpty());
        history.projectWindow(Float.NaN, projected);
        assertTrue(projected.isEmpty());

        history.advance(10f);
        history.evictOlderThan(Float.NaN);
        assertTrue(history.size() <= 1);
    }

    @Test
    void compactionPreservesOrderAfterManyEvictions() {
        var history = new TrailHistoryWindow();
        var projected = new TrailParticle.TailArray();
        for (int i = 1; i <= 200; i++) {
            history.advance(1f);
            history.record(new Vector3f(i, 0f, 0f), 0.01f, 5f);
            history.evictOlderThan(5f);
        }
        history.projectWindow(5f, projected);
        assertEquals(6, projected.size());
        for (int i = 0; i < projected.size(); i++) {
            assertEquals(195f + i, projected.getPosition(i).x, 1e-4f);
        }
    }
}
