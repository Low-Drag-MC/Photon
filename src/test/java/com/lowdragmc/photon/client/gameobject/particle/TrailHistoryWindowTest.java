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

        // a head creeping within minVertexDistance keeps the first sample where the trail began
        history.advance(2f);
        history.record(new Vector3f(1.01f, 0f, 0f), 0.5f, 5f);
        assertEquals(1, history.size());
        assertEquals(1f, history.sampleTime(0), 1e-6f);
        assertEquals(1f, history.samplePosition(0, new Vector3f()).x, 1e-6f);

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

    private static void assertNoCoincidentNeighbours(TrailParticle.TailArray points, String when) {
        for (int i = 0; i + 1 < points.size(); i++) {
            float d = points.getPosition(i).distanceSquared(points.getPosition(i + 1));
            assertTrue(d > TrailHistoryWindow.COINCIDENT_DISTANCE_SQ,
                    when + ": points " + i + "/" + (i + 1) + " coincide in " + describe(points));
        }
    }

    private static String describe(TrailParticle.TailArray points) {
        var sb = new StringBuilder("[");
        for (int i = 0; i < points.size(); i++) {
            sb.append(points.getPosition(i)).append(" life=").append(points.getLifeTime(i)).append("; ");
        }
        return sb.append(']').toString();
    }

    @Test
    void restingTrailCollapsesToOneVertexWithoutZeroLengthSegments() {
        var history = new TrailHistoryWindow();
        var projected = new TrailParticle.TailArray();
        var frame = new TrailParticle.TailArray();
        var rest = new Vector3f(3f, 1f, 2f);
        // moves in, then rests for many windows: the expired anchor is re-recorded at the same spot
        for (int tick = 1; tick <= 60; tick++) {
            history.advance(1f);
            var pos = tick <= 4 ? new Vector3f(tick - 1f, 1f, 2f) : rest;
            history.record(pos, 0.05f, 5f);
            history.evictOlderThan(8f);
            history.projectWindow(5f, projected);
            assertNoCoincidentNeighbours(projected, "tick " + tick);
            for (float pt = 0f; pt < 1f; pt += 0.25f) {
                history.projectFrame(history.clock() + pt, 5f, rest, frame);
                assertNoCoincidentNeighbours(frame, "tick " + tick + " pt " + pt);
            }
            if (tick >= 15) {
                assertEquals(1, projected.size(), "tick " + tick + ": " + describe(projected));
                assertEquals(1, frame.size(), "tick " + tick + ": " + describe(frame));
                assertEquals(0f, projected.getPosition(0).distance(rest), 1e-6f);
            }
        }
        assertTrue(history.size() > 1, "the rest point is re-recorded once per window");
    }

    /** The tail end the pre-fix renderer drew: the legacy partial-tick lerp run over the tick projection. */
    private static float legacyTailEndX(TrailParticle.TailArray raw, float headX, float partialTicks) {
        int n = raw.size() + 1;
        float[] x = new float[n];
        float[] life = new float[n];
        for (int i = 0; i < raw.size(); i++) {
            x[i] = raw.getPosition(i).x;
            life[i] = raw.getLifeTime(i);
        }
        x[n - 1] = headX;
        life[n - 1] = 100;
        float lerpDur = 0, t = 0;
        if (raw.size() > 1) {
            lerpDur = raw.getLifeTime(1) - raw.getLifeTime(0);
            if (lerpDur > 1e-6f) t = 1 - (raw.getLifeTime(0) + 1 - partialTicks) / lerpDur;
        }
        for (int i = 0; i < n - 1; i++) {
            if (life[i] - partialTicks < 0f && life[i + 1] - partialTicks < 0) continue;
            float currT = 0, nextT = 0;
            if (lerpDur > 1e-6f) {
                currT = life[i] / lerpDur;
                nextT = life[i + 1] / lerpDur;
                if (nextT < t) continue;
                if (currT <= t && t <= nextT && nextT - currT > 1e-6f) {
                    return x[i] + (x[i + 1] - x[i]) * ((t - currT) / (nextT - currT));
                }
            }
            return x[i];
        }
        return Float.NaN;
    }

    @Test
    void frameProjectionTailEndNeverJumpsBackward() {
        // 0.4 blocks/tick with minVertexDistance 0.75: a sample every other tick. Each tick records the head
        // where it stood when the tick began, as TrailParticle does.
        float speed = 0.4f, window = 5f;
        var history = new TrailHistoryWindow();
        var tickProjection = new TrailParticle.TailArray();
        var frame = new TrailParticle.TailArray();
        float lastLegacy = Float.NEGATIVE_INFINITY, lastFrame = Float.NEGATIVE_INFINITY;
        int legacyBackward = 0;
        for (int tick = 1; tick <= 50; tick++) {
            history.advance(1f);
            history.record(new Vector3f(speed * (tick - 1), 0f, 0f), 0.75f, window);
            history.evictOlderThan(window);
            history.projectWindow(window, tickProjection);
            for (int f = 0; f < 4; f++) {
                float pt = f / 4f;
                float headX = speed * (tick - 1 + pt);
                float legacy = legacyTailEndX(tickProjection, headX, pt);
                if (legacy < lastLegacy - 1e-4f) legacyBackward++;
                lastLegacy = legacy;

                history.projectFrame(tick + pt, window, new Vector3f(headX, 0f, 0f), frame);
                float tailEnd = frame.getPosition(0).x;
                assertTrue(tailEnd >= lastFrame - 1e-4f, "tick " + tick + " pt " + pt + ": tail end went back from "
                        + lastFrame + " to " + tailEnd);
                lastFrame = tailEnd;
                assertEquals(headX, frame.getPosition(frame.size() - 1).x, 1e-5f, "the frame ends at the head");
                if (tick > 7) {
                    // the path drawn covers exactly the last `window` ticks of the head's motion
                    assertEquals(headX - speed * window, tailEnd, 1e-4f, "tick " + tick + " pt " + pt);
                }
            }
        }
        assertTrue(legacyBackward > 10, "the case reproduces the old sawtooth (" + legacyBackward + " backward jumps)");
    }

    @Test
    void frameProjectionCutsTheGapToTheHeadWhenEverySampleExpired() {
        var history = new TrailHistoryWindow();
        var frame = new TrailParticle.TailArray();
        history.advance(1f);
        history.record(new Vector3f(0f, 0f, 0f), 0.5f, 2f);
        history.advance(1f);
        history.record(new Vector3f(1f, 0f, 0f), 0.5f, 2f);
        history.advance(3f);
        history.evictOlderThan(2f);
        // cutoff 4 is past both samples (stamps 1, 2): the tail end lies on the last sample -> head segment
        history.projectFrame(6f, 2f, new Vector3f(2f, 0f, 0f), frame);
        assertEquals(2, frame.size(), describe(frame));
        assertEquals(1.5f, frame.getPosition(0).x, 1e-6f);
        assertEquals(0f, frame.getLifeTime(0), 1e-6f);
        assertEquals(2f, frame.getPosition(1).x, 1e-6f);
        assertEquals(2f, frame.getLifeTime(1), 1e-6f);

        // a removed trail (no head) with every sample expired draws nothing
        history.projectFrame(6f, 2f, null, frame);
        assertTrue(frame.isEmpty(), describe(frame));
    }

    @Test
    void aTranslatedCopyMovesEverySampleAndLeavesTheSourceAlone() {
        var history = new TrailHistoryWindow();
        for (int tick = 1; tick <= 200; tick++) {
            history.advance(1f);
            history.record(new Vector3f(tick, 0.5f * tick, -tick), 0f, 50f);
            history.evictOlderThan(50f);
        }
        // 150..200 plus the one before the cutoff
        assertEquals(52, history.size());
        var moved = history.translated(1024, 0, -4096);
        assertEquals(history.size(), moved.size());
        assertEquals(history.clock(), moved.clock());
        var a = new Vector3f();
        var b = new Vector3f();
        for (int i = 0; i < history.size(); i++) {
            history.samplePosition(i, a);
            moved.samplePosition(i, b);
            assertEquals(new Vector3f(a.x + 1024, a.y, a.z - 4096), b);
            assertEquals(history.sampleTime(i), moved.sampleTime(i));
        }
        assertEquals(149f, history.samplePosition(0, a).x);

        moved.record(new Vector3f(), 0f, 50f);
        assertEquals(52, history.size());
        assertTrue(new TrailHistoryWindow().translated(1, 2, 3).isEmpty());
    }

    @Test
    void decayMatchesTheLegacyRebuildAndKeepsOrder() {
        var tails = new TrailParticle.TailArray();
        float[] lives = {0.5f, 3f, 1f, 0f, 2.25f, -0f};
        for (int i = 0; i < lives.length; i++) {
            tails.add(i, 2 * i, 3 * i, lives[i]);
        }
        tails.decay(1f);
        // legacy: lifeTime -= dt on every point, then keep those still >= 0
        assertEquals(3, tails.size());
        float[] keptX = {1, 2, 4};
        float[] keptLife = {2f, 0f, 1.25f};
        for (int i = 0; i < 3; i++) {
            assertEquals(keptX[i], tails.getPosition(i).x);
            assertEquals(2 * keptX[i], tails.getPosition(i).y);
            assertEquals(keptLife[i], tails.getLifeTime(i));
        }
    }
}
