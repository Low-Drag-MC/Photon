package com.lowdragmc.photon.client.gameobject.particle;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TrailSampleClockTest {

    private record Sample(double time, Vector3f position, Quaternionf rotation) {
    }

    private static final class Recorder implements TrailSampleClock.Sink {
        final List<Sample> samples = new ArrayList<>();

        @Override
        public void sample(double time, Vector3f position, Quaternionf rotation) {
            samples.add(new Sample(time, new Vector3f(position), new Quaternionf(rotation)));
        }
    }

    private static Vector3f at(float x) {
        return new Vector3f(x, 0, 0);
    }

    private static final Quaternionf NONE = new Quaternionf();

    @Test
    void tickModeRecordsNothing() {
        var clock = new TrailSampleClock();
        var recorder = new Recorder();
        clock.catchUp(TrailSamplingMode.Tick, 60, 1, 1, 1, at(1), NONE, null, recorder);
        assertTrue(recorder.samples.isEmpty());
        assertTrue(Double.isNaN(clock.cursor()));
    }

    @Test
    void frameModeRecordsEachNewTimeOnce() {
        var clock = new TrailSampleClock();
        var recorder = new Recorder();
        clock.catchUp(TrailSamplingMode.Frame, 60, 0.25, 0, 1, at(1), NONE, null, recorder);
        // the same frame drawn again (another pass) and an older time record nothing
        clock.catchUp(TrailSamplingMode.Frame, 60, 0.25, 0, 1, at(2), NONE, null, recorder);
        clock.catchUp(TrailSamplingMode.Frame, 60, 0.2, 0, 1, at(3), NONE, null, recorder);
        clock.catchUp(TrailSamplingMode.Frame, 60, 0.5, 0, 1, at(4), NONE, null, recorder);
        assertEquals(2, recorder.samples.size());
        assertEquals(0.25, recorder.samples.get(0).time(), 1e-9);
        assertEquals(1f, recorder.samples.get(0).position().x);
        assertEquals(0.5, recorder.samples.get(1).time(), 1e-9);
        assertEquals(4f, recorder.samples.get(1).position().x);
    }

    @Test
    void fixedRateFillsTheGridBetweenCallsByInterpolating() {
        var clock = new TrailSampleClock();
        var recorder = new Recorder();
        // 60 Hz: a point every third of a tick
        clock.catchUp(TrailSamplingMode.FixedRate, 60, 0, 0, 1, at(0), NONE, null, recorder);
        clock.catchUp(TrailSamplingMode.FixedRate, 60, 1, 1, 1, at(3), NONE, null, recorder);
        assertEquals(4, recorder.samples.size());
        double[] times = {0, 1 / 3.0, 2 / 3.0, 1};
        for (int i = 0; i < times.length; i++) {
            assertEquals(times[i], recorder.samples.get(i).time(), 1e-9);
            assertEquals((float) (times[i] * 3), recorder.samples.get(i).position().x, 1e-5f);
        }
        // the frame drawn twice catches up once
        clock.catchUp(TrailSamplingMode.FixedRate, 60, 1.5, 1, 1, at(4.5f), NONE, null, recorder);
        clock.catchUp(TrailSamplingMode.FixedRate, 60, 1.5, 1, 1, at(9), NONE, null, recorder);
        assertEquals(5, recorder.samples.size());
        assertEquals(4 / 3.0, recorder.samples.get(4).time(), 1e-9);
        assertEquals(4f, recorder.samples.get(4).position().x, 1e-5f);
        // interpolation starts from the newest pose seen (t 1.5), not the newest sample (t 4/3)
        clock.catchUp(TrailSamplingMode.FixedRate, 60, 2, 2, 1, at(5.5f), NONE, null, recorder);
        assertEquals(5 / 3.0, recorder.samples.get(5).time(), 1e-9);
        assertEquals(4.5f + (5.5f - 4.5f) / 3f, recorder.samples.get(5).position().x, 1e-5f);
        assertEquals(2.0, clock.cursor(), 1e-9);
    }

    @Test
    void fixedRateAsksTheSamplerInPartialTicksOfTheLatestTick() {
        var clock = new TrailSampleClock();
        var recorder = new Recorder();
        List<Float> asked = new ArrayList<>();
        TrailPoseSampler arc = (partialTicks, position, rotation) -> {
            asked.add(partialTicks);
            float t = 10 + partialTicks * 0.5f; // the latest tick stands for t 10, a tick covers 0.5 (half speed)
            position.set((float) Math.cos(t), (float) Math.sin(t), 0);
            rotation.rotationZ(t);
            return true;
        };
        // 40 Hz on a half-speed clock: a point every half tick of the effect's own clock, one a game tick
        clock.catchUp(TrailSamplingMode.FixedRate, 40, 9, 9, 0.5f, at(0), NONE, arc, recorder);
        // the tick catches up on the game tick no frame saw, then frames at partial ticks 0.5 and 1
        clock.catchUp(TrailSamplingMode.FixedRate, 40, 10, 10, 0.5f, at(0), NONE, arc, recorder);
        clock.catchUp(TrailSamplingMode.FixedRate, 40, 10.25, 10, 0.5f, at(0), NONE, arc, recorder);
        clock.catchUp(TrailSamplingMode.FixedRate, 40, 10.5, 10, 0.5f, at(0), NONE, arc, recorder);
        assertEquals(4, recorder.samples.size());
        assertEquals(List.of(-1f, 0f, 1f), asked);
        for (int i = 1; i < recorder.samples.size(); i++) {
            var sample = recorder.samples.get(i);
            float t = (float) sample.time();
            assertEquals(9 + i * 0.5f, t, 1e-6f);
            assertEquals(Math.cos(t), sample.position().x, 1e-5);
            assertEquals(Math.sin(t), sample.position().y, 1e-5);
            var right = sample.rotation().transform(new Vector3f(1, 0, 0));
            assertEquals(Math.cos(t), right.x, 1e-5);
            assertEquals(Math.sin(t), right.y, 1e-5);
        }
    }

    @Test
    void samplerThatDoesNotKnowFallsBackToInterpolation() {
        var clock = new TrailSampleClock();
        var recorder = new Recorder();
        TrailPoseSampler onlyForward = (partialTicks, position, rotation) -> {
            if (partialTicks < 0) return false;
            position.set(100, 0, 0);
            rotation.identity();
            return true;
        };
        clock.catchUp(TrailSamplingMode.FixedRate, 20, 0, 0, 1, at(0), NONE, onlyForward, recorder);
        clock.catchUp(TrailSamplingMode.FixedRate, 40, 1, 1, 1, at(2), NONE, onlyForward, recorder);
        // 40 Hz: t 0.5 is before the latest tick, so it is interpolated; t 1 is the tick itself
        assertEquals(3, recorder.samples.size());
        assertEquals(1f, recorder.samples.get(1).position().x, 1e-5f);
        assertEquals(100f, recorder.samples.get(2).position().x, 1e-5f);
    }

    @Test
    void rotationsAreSlerpedTheShortWay() {
        var clock = new TrailSampleClock();
        var recorder = new Recorder();
        clock.catchUp(TrailSamplingMode.FixedRate, 40, 0, 0, 1, at(0), new Quaternionf().rotationY(0), null, recorder);
        // the same turn written with the opposite sign: a plain blend would swing the long way round
        var turned = new Quaternionf().rotationY((float) Math.toRadians(170));
        turned.set(-turned.x, -turned.y, -turned.z, -turned.w);
        clock.catchUp(TrailSamplingMode.FixedRate, 40, 1, 1, 1, at(0), turned, null, recorder);
        var middle = recorder.samples.get(1).rotation();
        var forward = middle.transform(new Vector3f(0, 0, -1));
        float angle = (float) Math.toDegrees(Math.atan2(-forward.x, -forward.z));
        assertEquals(85f, angle, 1e-2f);
    }

    @Test
    void aLongHitchSamplesOnlyItsNewestStretch() {
        var clock = new TrailSampleClock();
        var recorder = new Recorder();
        clock.catchUp(TrailSamplingMode.FixedRate, 1000, 0, 0, 1, at(0), NONE, null, recorder);
        recorder.samples.clear();
        clock.catchUp(TrailSamplingMode.FixedRate, 1000, 100, 100, 1, at(100), NONE, null, recorder);
        assertEquals(TrailSampleClock.MAX_CATCH_UP, recorder.samples.size());
        assertEquals(100.0, recorder.samples.getLast().time(), 1e-6);
        assertEquals(100f, recorder.samples.getLast().position().x, 1e-3f);
    }

    @Test
    void changingTheModeStartsOver() {
        var clock = new TrailSampleClock();
        var recorder = new Recorder();
        clock.catchUp(TrailSamplingMode.FixedRate, 60, 0, 0, 1, at(0), NONE, null, recorder);
        clock.catchUp(TrailSamplingMode.Frame, 60, 5, 5, 1, at(5), NONE, null, recorder);
        clock.catchUp(TrailSamplingMode.FixedRate, 60, 6, 6, 1, at(6), NONE, null, recorder);
        // no line of points from the old anchor across the gap: each switch starts with the pose it is given
        assertEquals(3, recorder.samples.size());
        assertEquals(6.0, recorder.samples.get(2).time(), 1e-9);
    }

    @Test
    void nonFiniteInputsRecordNothingAndLeaveTheClockAsItWas() {
        var clock = new TrailSampleClock();
        var recorder = new Recorder();
        clock.catchUp(TrailSamplingMode.FixedRate, 60, 0, 0, 1, at(0), NONE, null, recorder);
        clock.catchUp(TrailSamplingMode.FixedRate, 60, Double.NaN, 0, 1, at(1), NONE, null, recorder);
        clock.catchUp(TrailSamplingMode.FixedRate, 60, 1, 1, 1, at(Float.NaN), NONE, null, recorder);
        assertEquals(1, recorder.samples.size());
        // a sampler answering with garbage is not believed: the pose is interpolated instead
        TrailPoseSampler broken = (partialTicks, position, rotation) -> {
            position.set(Float.NaN);
            return true;
        };
        clock.catchUp(TrailSamplingMode.FixedRate, 60, 1, 1, 1, at(3), NONE, broken, recorder);
        assertEquals(4, recorder.samples.size());
        for (var sample : recorder.samples) assertTrue(sample.position().isFinite() && sample.rotation().isFinite());
        assertEquals(1f, recorder.samples.get(1).position().x, 1e-5f);
    }

    @Test
    void aNewRateTakesOverFromTheNewestSample() {
        var clock = new TrailSampleClock();
        var recorder = new Recorder();
        clock.catchUp(TrailSamplingMode.FixedRate, 60, 0, 0, 1, at(0), NONE, null, recorder);
        clock.catchUp(TrailSamplingMode.FixedRate, 60, 1, 1, 1, at(1), NONE, null, recorder);
        clock.catchUp(TrailSamplingMode.FixedRate, 20, 3, 3, 1, at(3), NONE, null, recorder);
        double[] times = {0, 1 / 3.0, 2 / 3.0, 1, 2, 3};
        assertEquals(times.length, recorder.samples.size());
        for (int i = 0; i < times.length; i++) assertEquals(times[i], recorder.samples.get(i).time(), 1e-9);
    }

    @Test
    void aRateThatIsNoRateSamplesEachNewTime() {
        for (float rate : new float[]{0, -5, Float.NaN}) {
            var clock = new TrailSampleClock();
            var recorder = new Recorder();
            clock.catchUp(TrailSamplingMode.FixedRate, rate, 0, 0, 1, at(0), NONE, null, recorder);
            clock.catchUp(TrailSamplingMode.FixedRate, rate, 0.4, 0, 1, at(1), NONE, null, recorder);
            clock.catchUp(TrailSamplingMode.FixedRate, rate, 0.4, 0, 1, at(2), NONE, null, recorder);
            assertEquals(2, recorder.samples.size(), "rate " + rate);
            assertEquals(0.4, clock.cursor(), 1e-9);
        }
    }

    @Test
    void aRateAboveTheFastestSamplesAtTheFastest() {
        for (float rate : new float[]{5000, 1e12f, Float.POSITIVE_INFINITY}) {
            var clock = new TrailSampleClock();
            var recorder = new Recorder();
            clock.catchUp(TrailSamplingMode.FixedRate, rate, 0, 0, 1, at(0), NONE, null, recorder);
            clock.catchUp(TrailSamplingMode.FixedRate, rate, 1, 0, 1, at(1), NONE, null, recorder);
            assertEquals(1 + TrailSampleClock.MAX_RATE / 20, recorder.samples.size(), "rate " + rate);
            for (int i = 1; i < recorder.samples.size(); i++) {
                assertEquals(20.0 / TrailSampleClock.MAX_RATE, recorder.samples.get(i).time() - recorder.samples.get(i - 1).time(), 1e-9);
            }
        }
    }

    @Test
    void owesOnlyWhatANewerPoseWouldRecord() {
        var clock = new TrailSampleClock();
        var recorder = new Recorder();
        assertFalse(clock.owes(TrailSamplingMode.Tick, 1));
        assertFalse(clock.owes(TrailSamplingMode.FixedRate, Double.NaN));
        assertTrue(clock.owes(TrailSamplingMode.FixedRate, 0));
        clock.catchUp(TrailSamplingMode.FixedRate, 60, 1, 1, 1, at(0), NONE, null, recorder);
        assertEquals(1, clock.anchorTime(), 1e-9);
        assertFalse(clock.owes(TrailSamplingMode.FixedRate, 1));
        assertFalse(clock.owes(TrailSamplingMode.FixedRate, 0.5));
        assertTrue(clock.owes(TrailSamplingMode.FixedRate, 1.1));
        assertTrue(clock.owes(TrailSamplingMode.Frame, 1), "a mode change starts again");
        // a newer pose with no grid step yet records nothing, but is the pose interpolated from next
        clock.catchUp(TrailSamplingMode.FixedRate, 60, 1.1, 1, 1, at(1), NONE, null, recorder);
        assertEquals(1, recorder.samples.size());
        assertEquals(1.1, clock.anchorTime(), 1e-9);
        assertFalse(clock.owes(TrailSamplingMode.FixedRate, 1.1));
    }

    @Test
    void retimeStretchesWhatLiesAfterTheOrigin() {
        var clock = new TrailSampleClock();
        var recorder = new Recorder();
        clock.catchUp(TrailSamplingMode.FixedRate, 60, 10, 10, 1, at(0), NONE, null, recorder);
        clock.catchUp(TrailSamplingMode.FixedRate, 60, 10.75, 10, 1, at(3), NONE, null, recorder);
        assertEquals(10 + 2 / 3.0, clock.cursor(), 1e-9);
        // the tick spanned a quarter of what the frames took: they stood for 10 + a quarter of their offsets
        clock.retime(10, 0.25);
        assertEquals(10 + 1 / 6.0, clock.cursor(), 1e-9);
        assertEquals(10.1875, clock.anchorTime(), 1e-9);
        clock.catchUp(TrailSamplingMode.FixedRate, 60, 10.4, 10.4, 0.25f, at(4), NONE, null, recorder);
        // the next step on the grid, from the anchor's pose
        assertEquals(4, recorder.samples.size());
        assertEquals(10 + 1 / 3.0, recorder.samples.get(3).time(), 1e-9);
        float f = (float) ((1 / 3.0 - 0.1875) / (0.4 - 0.1875));
        assertEquals(3 + f, recorder.samples.get(3).position().x, 1e-4);
        // times before the origin stay
        clock.retime(20, 2);
        assertEquals(10 + 1 / 3.0, clock.cursor(), 1e-9);
    }

    @Test
    void stepsARetimeStretchedBehindTheNewestPoseLieBetweenItAndTheNewestSample() {
        var clock = new TrailSampleClock();
        var recorder = new Recorder();
        clock.catchUp(TrailSamplingMode.FixedRate, 60, 10, 10, 0.5f, at(0), NONE, null, recorder);
        clock.catchUp(TrailSamplingMode.FixedRate, 60, 10.2, 10, 0.5f, at(1), NONE, null, recorder);
        clock.catchUp(TrailSamplingMode.FixedRate, 60, 10.45, 10, 0.5f, at(2), NONE, null, recorder);
        assertEquals(10 + 1 / 3.0, clock.cursor(), 1e-9);
        float cursorX = recorder.samples.getLast().position().x;
        // the tick took 3 where its frames took half: steps 12 1/3 and 12 2/3 fall before the newest pose seen
        clock.retime(10, 6);
        assertEquals(12, clock.cursor(), 1e-9);
        assertEquals(12.7, clock.anchorTime(), 1e-9);
        clock.catchUp(TrailSamplingMode.FixedRate, 60, 13, 13, 3, at(3), NONE, null, recorder);
        assertEquals(5, recorder.samples.size());
        double previous = 12;
        for (var sample : recorder.samples.subList(2, recorder.samples.size())) {
            double time = sample.time();
            assertTrue(time > previous);
            previous = time;
            float expected = time <= 12.7
                    ? cursorX + (float) ((time - 12) / 0.7) * (2 - cursorX)
                    : 2 + (float) ((time - 12.7) / 0.3);
            assertEquals(expected, sample.position().x, 1e-4, "at " + time);
        }
    }

    @Test
    void resetStartsAgainWithThePoseGiven() {
        var clock = new TrailSampleClock();
        var recorder = new Recorder();
        clock.catchUp(TrailSamplingMode.FixedRate, 60, 0, 0, 1, at(0), NONE, null, recorder);
        clock.reset();
        assertTrue(Double.isNaN(clock.cursor()));
        clock.catchUp(TrailSamplingMode.FixedRate, 60, 5.1, 5, 1, at(9), NONE, null, recorder);
        assertEquals(2, recorder.samples.size());
        assertEquals(5.1, recorder.samples.get(1).time(), 1e-9);
        assertEquals(9f, recorder.samples.get(1).position().x);
        // and the grid carries on from there
        clock.catchUp(TrailSamplingMode.FixedRate, 60, 5.5, 5, 1, at(9), NONE, null, recorder);
        assertEquals(16 / 3.0, recorder.samples.get(2).time(), 1e-9);
    }

    @Test
    void exactlyTheMostOneCallRecordsIsNotCutShort() {
        var clock = new TrailSampleClock();
        var recorder = new Recorder();
        clock.catchUp(TrailSamplingMode.FixedRate, 20, 0, 0, 1, at(0), NONE, null, recorder);
        recorder.samples.clear();
        clock.catchUp(TrailSamplingMode.FixedRate, 20, TrailSampleClock.MAX_CATCH_UP, 0, 1,
                at(TrailSampleClock.MAX_CATCH_UP), NONE, null, recorder);
        assertEquals(TrailSampleClock.MAX_CATCH_UP, recorder.samples.size());
        assertEquals(1.0, recorder.samples.getFirst().time(), 1e-9);
    }

    @Test
    void historyRecordsAheadOfItsClockButNeverBack() {
        var history = new TrailHistoryWindow();
        history.record(at(0), 0f, 10f);
        history.record(at(1), 0.5f, 0f, 10f);
        history.record(at(2), 0.25f, 0f, 10f);
        history.advance(1f);
        history.record(at(3), 0f, 10f);
        assertEquals(3, history.size());
        assertEquals(0.5f, history.sampleTime(1));
        assertEquals(1f, history.sampleTime(2));
        // a sample closer than the min distance to the last one is dropped, at any time
        history.record(at(3.01f), 1.5f, 0.1f, 10f);
        assertEquals(3, history.size());
    }

    private static Matrix4f place(float x) {
        return new Matrix4f().translation(x, 0, 0);
    }

    @Test
    void aTickThatSeesTheLastFramesPoseWaitsForTheNextFrame() {
        var clock = new TrailSampleClock();
        assertFalse(clock.holdsTick(place(0), true, 0, 0, at(1)), "nothing drawn yet");
        clock.beginFrame(place(1));
        assertTrue(clock.holdsTick(place(1), false, 1, 1, at(1)), "where the frame left it");
        assertEquals(1, clock.heldTime());
        clock.translate(4, 0, 0);
        assertEquals(at(5), clock.heldPosition());
        clock.beginFrame(place(2));
        assertNull(clock.heldPosition(), "the frame records it");
        assertFalse(clock.holdsTick(place(3), false, 2, 2, at(1)), "the tick moved it");
        assertNull(clock.heldPosition());
        clock.beginFrame(place(4));
        assertTrue(clock.holdsTick(place(5), true, 3, 3, at(1)), "the tick moved it, but not all that carries it");
        clock.beginFrame(place(6));
        assertFalse(clock.holdsTick(null, true, 4, 4, at(1)), "a head nothing carries");
    }

    @Test
    void aTickRecordsWhileNothingMoves() {
        var clock = new TrailSampleClock();
        for (int tick = 0; tick < 4; tick++) {
            assertFalse(clock.holdsTick(place(0), true, tick, tick, at(1)));
            clock.beginFrame(place(0));
        }
        // the first thing it saw was a frame
        clock = new TrailSampleClock();
        clock.beginFrame(place(0));
        assertFalse(clock.holdsTick(place(0), true, 1, 1, at(1)));
    }

    @Test
    void aHitchWaitsOnButAHiddenTrailRecords() {
        var clock = new TrailSampleClock();
        clock.holdsTick(place(0), true, 0, 0, at(1));
        clock.beginFrame(place(1));
        int held = 0;
        while (clock.holdsTick(place(1), true, 1, 1 + held, at(1))) held++;
        assertEquals(10, held, "as many ticks as a frame runs");
        assertFalse(clock.holdsTick(place(1), true, 1, 20, at(1)), "and not again until a frame");

        clock.beginFrame(place(2));
        assertTrue(clock.holdsTick(place(2), true, 2, 21, at(1)));
        assertTrue(clock.holdsTick(place(2), true, 2, 22, at(1)));
        assertFalse(clock.holdsTick(place(3), true, 3, 23, at(1)), "a frame drew others only");
        assertFalse(clock.holdsTick(place(4), true, 4, 24, at(1)));
    }

    @Test
    void resetForgetsThePoseLeftToAFrame() {
        var clock = new TrailSampleClock();
        clock.holdsTick(place(0), true, 0, 0, at(1));
        clock.beginFrame(place(1));
        assertTrue(clock.holdsTick(place(1), true, 1, 1, at(1)));
        clock.reset();
        assertNull(clock.heldPosition());
    }
}
