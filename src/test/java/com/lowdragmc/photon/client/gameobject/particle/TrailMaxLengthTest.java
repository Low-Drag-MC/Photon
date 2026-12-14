package com.lowdragmc.photon.client.gameobject.particle;

import org.joml.Vector3f;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TrailMaxLengthTest {

    private static TrailParticle.TailArray line(float... xs) {
        var tails = new TrailParticle.TailArray();
        for (int i = 0; i < xs.length; i++) {
            tails.add(new TrailParticle.Tail(new Vector3f(xs[i], 0, 0), i, new Vector4f(i, i, i, 1), i * 10));
        }
        return tails;
    }

    @Test
    void shorterPathOrNoLimitIsUntouched() {
        var tails = line(0, 1, 2, 3);
        assertFalse(tails.trimToLength(3f, null));
        assertFalse(tails.trimToLength(0f, null));
        assertFalse(tails.trimToLength(Float.NaN, null));
        assertFalse(tails.trimToLength(Float.POSITIVE_INFINITY, null));
        assertEquals(4, tails.size());
        assertEquals(0f, tails.getPosition(0).x);
    }

    @Test
    void cutsTheOldestEndAndInterpolatesTheNewTail() {
        var tails = line(0, 1, 2, 3, 4, 5);
        assertTrue(tails.trimToLength(2.25f, null));
        assertEquals(4, tails.size());
        assertEquals(2.75f, tails.getPosition(0).x, 1e-5f);
        // a quarter of the way from point 3 back to point 2
        assertEquals(2.75f, tails.getLifeTime(0), 1e-5f);
        assertEquals(27.5f, tails.getWidth(0), 1e-4f);
        assertEquals(2.75f, tails.getColor(0).x, 1e-5f);
        assertEquals(3f, tails.getPosition(1).x);
        assertEquals(5f, tails.getPosition(3).x);
        assertEquals(5f, tails.getLifeTime(3));
    }

    @Test
    void measuresAlongThePathNotTheChord() {
        var tails = new TrailParticle.TailArray();
        tails.add(0, 0, 0, 0);
        tails.add(3, 0, 0, 1);
        tails.add(3, 4, 0, 2);
        // 4 + 1 along the bend; the chord to the old tail would already be 5
        assertTrue(tails.trimToLength(5f, null));
        assertEquals(3, tails.size());
        assertEquals(2f, tails.getPosition(0).x, 1e-5f);
        assertEquals(0f, tails.getPosition(0).y, 1e-5f);
    }

    @Test
    void limitOnAStoredPointKeepsNoZeroLengthSegment() {
        var tails = line(0, 1, 2, 3);
        assertTrue(tails.trimToLength(2f, null));
        assertEquals(3, tails.size());
        assertEquals(1f, tails.getPosition(0).x, 1e-6f);
        assertEquals(1f, tails.getLifeTime(0), 1e-6f);
    }

    @Test
    void liveHeadCountsTowardsTheLength() {
        var tails = line(0, 1, 2, 3);
        assertTrue(tails.trimToLength(2f, new Vector3f(4, 0, 0)));
        assertEquals(2, tails.size());
        assertEquals(2f, tails.getPosition(0).x, 1e-6f);

        // the cut falls between the last point and the head: one point left, keeping the newest point's values
        tails = line(0, 1, 2, 3);
        assertTrue(tails.trimToLength(0.5f, new Vector3f(5, 0, 0)));
        assertEquals(1, tails.size());
        assertEquals(4.5f, tails.getPosition(0).x, 1e-6f);
        assertEquals(3f, tails.getLifeTime(0));
        assertEquals(30f, tails.getWidth(0));
    }

    @Test
    void lengthFadeFallsToZeroAtTheCut() {
        var tails = line(0, 1, 2, 3, 4, 5, 6, 7, 8);
        tails.trimToLength(4f, null);
        tails.fadeToLength(4f, 0.5f, null);
        // the last 2 of the 4 fade out: from the head at 8, 6 is where it starts and 4 is the cut
        assertEquals(5, tails.size());
        assertEquals(0f, tails.getColor(0).w, 1e-6f);
        assertEquals(0.5f, tails.getColor(1).w, 1e-6f);
        assertEquals(1f, tails.getColor(2).w, 1e-6f);
        assertEquals(1f, tails.getColor(4).w, 1e-6f);
        // rgb is left to the color curves
        assertEquals(4f, tails.getColor(0).x, 1e-6f);
    }

    @Test
    void lengthFadeMultipliesTheAlphaAlreadyThere() {
        var tails = new TrailParticle.TailArray();
        for (int i = 0; i < 4; i++) tails.add(new TrailParticle.Tail(new Vector3f(i, 0, 0), i, new Vector4f(1, 1, 1, 0.5f), 1));
        tails.fadeToLength(4f, 0.5f, null);
        // 3 long: point 0 is 1 short of the cut, half way into the fade
        assertEquals(0.25f, tails.getColor(0).w, 1e-6f);
        assertEquals(0.5f, tails.getColor(1).w, 1e-6f);
    }

    @Test
    void lengthFadeMeasuresFromTheLiveHead() {
        var tails = line(0, 1, 2, 3);
        tails.fadeToLength(4f, 0.5f, new Vector3f(4, 0, 0));
        assertEquals(0f, tails.getColor(0).w, 1e-6f);
        assertEquals(0.5f, tails.getColor(1).w, 1e-6f);
        assertEquals(1f, tails.getColor(3).w, 1e-6f);
        // a head that is no position at all is ignored, as by the cut
        tails = line(0, 1, 2, 3);
        tails.fadeToLength(4f, 0.5f, new Vector3f(Float.NaN, 0, 0));
        assertEquals(0.5f, tails.getColor(0).w, 1e-6f);
    }

    @Test
    void noFadeOrNoLimitLeavesTheAlphaAlone() {
        for (float[] args : new float[][]{{4f, 0f}, {0f, 0.5f}, {Float.NaN, 0.5f}, {Float.POSITIVE_INFINITY, 0.5f}, {4f, Float.NaN}}) {
            var tails = line(0, 1, 2, 3, 4, 5, 6);
            tails.fadeToLength(args[0], args[1], null);
            for (int i = 0; i < tails.size(); i++) assertEquals(1f, tails.getColor(i).w, "fade " + args[1] + " max " + args[0]);
        }
        // more than the whole length clamps to fading over all of it
        var tails = line(0, 1, 2, 3, 4);
        tails.fadeToLength(4f, 5f, null);
        assertEquals(0f, tails.getColor(0).w, 1e-6f);
        assertEquals(0.75f, tails.getColor(3).w, 1e-6f);
    }

    @Test
    void copyFromIsIndependentOfTheSource() {
        var source = line(0, 1, 2, 3);
        var copy = new TrailParticle.TailArray();
        copy.add(9, 9, 9, 9);
        copy.copyFrom(source, 0);
        copy.trimToLength(1f, null);
        assertEquals(4, source.size());
        assertEquals(0f, source.getPosition(0).x);
        assertEquals(2, copy.size());
    }

    @Test
    void copyingFromTheOldestPointWithinTrimsTheSame() {
        var random = new java.util.Random(7);
        for (int run = 0; run < 2000; run++) {
            var source = new TrailParticle.TailArray();
            int count = 1 + random.nextInt(12);
            for (int i = 0; i < count; i++) {
                var position = new Vector3f(random.nextFloat() * 4, random.nextFloat() * 4, random.nextFloat() * 4);
                source.add(new TrailParticle.Tail(position, i, new Vector4f(random.nextFloat()), random.nextFloat()));
            }
            var head = random.nextBoolean() ? null : new Vector3f(random.nextFloat() * 4, 0, 0);
            float maxLength = random.nextInt(5) == 0 ? 0f : random.nextFloat() * 10;
            var whole = new TrailParticle.TailArray();
            whole.copyFrom(source, 0);
            whole.trimToLength(maxLength, head);
            var part = new TrailParticle.TailArray();
            int from = source.oldestWithin(maxLength, head);
            part.copyFrom(source, from);
            part.trimToLength(maxLength, head);
            assertEquals(whole.size(), part.size(), "run " + run);
            for (int i = 0; i < whole.size(); i++) {
                assertEquals(whole.getPosition(i), part.getPosition(i), "run " + run + " point " + i);
                assertEquals(whole.getColor(i), part.getColor(i), "run " + run + " point " + i);
                assertEquals(whole.getLifeTime(i), part.getLifeTime(i), "run " + run + " point " + i);
            }
        }
        // a long trail with a short cap copies only its newest stretch
        var xs = new float[100];
        for (int i = 0; i < xs.length; i++) xs[i] = i;
        assertEquals(96, line(xs).oldestWithin(2.5f, null));
    }
}
