package com.lowdragmc.photon.client.gameobject.particle.renderer;

import com.lowdragmc.photon.client.gameobject.particle.aratrail.AraTrailParticle.Point;
import com.lowdragmc.photon.client.gameobject.particle.aratrail.ElasticArray;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AraTrailMaxLengthTest {

    private static Point point(float x) {
        return new Point(new Vector3f(x, 0, 0), new Vector3f(), new Vector3f(1, 0, 0), new Vector3f(0, 0, 1),
                new Vector4f(1), 1, x, x);
    }

    @Test
    void lengthFadeRampsDownOverTheLastStretchBeforeTheCut() {
        assertEquals(1f, AraTrailParticleRenderer.lengthFadeAlpha(0f, 4f, 0.25f));
        assertEquals(1f, AraTrailParticleRenderer.lengthFadeAlpha(3f, 4f, 0.25f));
        assertEquals(0.5f, AraTrailParticleRenderer.lengthFadeAlpha(3.5f, 4f, 0.25f), 1e-6f);
        assertEquals(0f, AraTrailParticleRenderer.lengthFadeAlpha(4f, 4f, 0.25f));
        assertEquals(0f, AraTrailParticleRenderer.lengthFadeAlpha(4.001f, 4f, 0.25f));
        // a whole fade, and more than whole clamps to it
        assertEquals(0.75f, AraTrailParticleRenderer.lengthFadeAlpha(1f, 4f, 1f), 1e-6f);
        assertEquals(0.75f, AraTrailParticleRenderer.lengthFadeAlpha(1f, 4f, 3f), 1e-6f);
        // off: no fade, no limit, or values that are no number
        assertEquals(1f, AraTrailParticleRenderer.lengthFadeAlpha(4f, 4f, 0f));
        assertEquals(1f, AraTrailParticleRenderer.lengthFadeAlpha(4f, 0f, 0.25f));
        assertEquals(1f, AraTrailParticleRenderer.lengthFadeAlpha(4f, Float.NaN, 0.25f));
        assertEquals(1f, AraTrailParticleRenderer.lengthFadeAlpha(4f, Float.POSITIVE_INFINITY, 0.25f));
        assertEquals(1f, AraTrailParticleRenderer.lengthFadeAlpha(4f, 4f, Float.NaN));
    }

    @Test
    void cutsTheOldestEndWithoutTouchingTheSimulatedPoints() {
        var simulated = new Point[]{point(0), point(1), point(2), point(3), point(4)};
        var span = new ElasticArray<>(Point.class);
        for (var p : simulated) span.add(p);

        AraTrailParticleRenderer.trimToLength(span, 2.5f);

        assertEquals(4, span.size());
        var tail = span.get(0);
        assertEquals(1.5f, tail.position.x, 1e-5f);
        assertEquals(1.5f, tail.texcoord, 1e-5f);
        assertEquals(1.5f, tail.life, 1e-5f);
        assertSame(simulated[2], span.get(1));
        assertSame(simulated[4], span.get(3));
        for (int i = 0; i < simulated.length; i++) {
            assertEquals(i, simulated[i].position.x);
        }
    }

    @Test
    void coincidentNeighboursCollapseIntoTheNewerOne() {
        var older = point(0);
        var lastEmitted = point(1);
        var head = point(1.0005f); // drawn back onto the last emitted point
        var span = new ElasticArray<>(Point.class);
        span.add(older);
        span.add(lastEmitted);
        span.add(head);
        AraTrailParticleRenderer.dropCoincident(span);
        assertEquals(2, span.size());
        assertSame(older, span.get(0));
        assertSame(head, span.get(1));

        // a fully retracted tail sits on its successor
        span.clear();
        var retracted = point(2);
        var next = point(2);
        span.add(retracted);
        span.add(next);
        span.add(point(3));
        AraTrailParticleRenderer.dropCoincident(span);
        assertEquals(2, span.size());
        assertSame(next, span.get(0));

        // spaced points are kept as they are
        span.clear();
        for (int i = 0; i < 4; i++) span.add(point(i * 0.01f));
        AraTrailParticleRenderer.dropCoincident(span);
        assertEquals(4, span.size());
    }

    @Test
    void noLimitOrShortSpanIsUntouched() {
        var span = new ElasticArray<>(Point.class);
        for (int i = 0; i < 3; i++) span.add(point(i));
        AraTrailParticleRenderer.trimToLength(span, 0f);
        AraTrailParticleRenderer.trimToLength(span, Float.NaN);
        AraTrailParticleRenderer.trimToLength(span, 2f);
        assertEquals(3, span.size());
        assertEquals(0f, span.get(0).position.x);

        // exactly on a point: that point becomes the tail, no zero-length segment
        AraTrailParticleRenderer.trimToLength(span, 1f);
        assertEquals(2, span.size());
        assertEquals(1f, span.get(0).position.x);
    }

    @Test
    void theSpanStartsOnePointBeforeTheCutForTheSpline() {
        var points = new ElasticArray<>(Point.class);
        for (int i = 0; i < 10; i++) points.add(point(i));
        // 2.5 back from 9 falls between 6 and 7: the spline through 6..7 needs 5
        assertEquals(5, AraTrailParticleRenderer.oldestWithin(points, 0, 9, 2.5f));
        assertEquals(5, AraTrailParticleRenderer.oldestWithin(points, 5, 9, 2.5f));
        assertEquals(6, AraTrailParticleRenderer.oldestWithin(points, 6, 9, 2.5f));
        for (float off : new float[]{0f, -1f, Float.NaN, Float.POSITIVE_INFINITY, 20f}) {
            assertEquals(2, AraTrailParticleRenderer.oldestWithin(points, 2, 9, off), "max " + off);
        }
    }
}
