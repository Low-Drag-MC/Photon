package com.lowdragmc.photon.client.gameobject.particle.renderer;

import com.lowdragmc.photon.client.gameobject.particle.aratrail.AraTrailParticle.Point;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link RibbonSides#scales}: the flat ribbon built the way the mesh path builds it (sections along
 * tangent x normal, triangles (B1, B0, A0) and (A0, A1, B1) per segment) never has a triangle facing away from its
 * normal, on any path, and only the inside of a turn gives anything up.
 */
class AraTrailFoldTest {

    private record Ribbon(List<Vector3f> a, List<Vector3f> b, List<Vector3f> normals, float[] sides) {
    }

    /** Frames each point like walkSpan does (camera-facing), then applies the side scales. */
    private static Ribbon build(List<Vector3f> path, float[] widths, Vector3f camera) {
        return build(path, widths, camera, null, false);
    }

    /**
     * With {@code leaning}, each point's tangent is replaced by an arbitrary direction; with {@code average}, it is the
     * plain average of the two directions, as the other alignments take it.
     */
    private static Ribbon build(List<Vector3f> path, float[] widths, Vector3f camera, Random leaning, boolean average) {
        int n = path.size();
        float[] positions = new float[3 * n], offsets = new float[3 * n], normals = new float[3 * n];
        var normalList = new ArrayList<Vector3f>();
        for (int i = 0; i < n; i++) {
            var p = path.get(i);
            var next = i < n - 1 ? new Vector3f(path.get(i + 1)).sub(p).normalize() : null;
            var prev = i > 0 ? new Vector3f(p).sub(path.get(i - 1)).normalize() : null;
            if (next == null) next = prev;
            if (prev == null) prev = next;
            var tangent = new Vector3f();
            if (average) {
                tangent.set(next).add(prev).mul(0.5f);
                if (tangent.lengthSquared() < 1e-8f) tangent.set(prev);
            } else {
                AraTrailParticleRenderer.facingTangent(camera, p, next, prev, tangent);
            }
            if (leaning != null) {
                tangent.set(leaning.nextFloat() - 0.5f, leaning.nextFloat() - 0.5f, leaning.nextFloat() - 0.5f);
            }
            var normal = new Vector3f(camera).sub(p).normalize();
            var bitangent = new Vector3f(tangent).cross(normal).normalize().mul(widths[i]);
            put(positions, i, p);
            put(offsets, i, bitangent);
            put(normals, i, normal);
            normalList.add(normal);
        }
        var sides = new float[2 * n];
        RibbonSides.scales(positions, offsets, normals, n, 1, sides);
        var a = new ArrayList<Vector3f>();
        var b = new ArrayList<Vector3f>();
        for (int i = 0; i < n; i++) {
            var offset = new Vector3f(offsets[3 * i], offsets[3 * i + 1], offsets[3 * i + 2]);
            a.add(new Vector3f(path.get(i)).add(new Vector3f(offset).mul(sides[2 * i])));
            b.add(new Vector3f(path.get(i)).sub(new Vector3f(offset).mul(sides[2 * i + 1])));
        }
        return new Ribbon(a, b, normalList, sides);
    }

    private static void put(float[] array, int index, Vector3f value) {
        array[3 * index] = value.x;
        array[3 * index + 1] = value.y;
        array[3 * index + 2] = value.z;
    }

    /** Triangles facing against their normals (edge-on triangles and slivers, flat to rounding, count as neither). */
    private static int backward(Ribbon ribbon) {
        int backward = 0;
        for (int k = 0; k + 1 < ribbon.a.size(); k++) {
            var normal = new Vector3f(ribbon.normals.get(k)).add(ribbon.normals.get(k + 1));
            if (faces(ribbon.b.get(k + 1), ribbon.b.get(k), ribbon.a.get(k), normal) < -0.05f) backward++;
            if (faces(ribbon.a.get(k), ribbon.a.get(k + 1), ribbon.b.get(k + 1), normal) < -0.05f) backward++;
        }
        return backward;
    }

    private static float faces(Vector3f p0, Vector3f p1, Vector3f p2, Vector3f normal) {
        var geometric = new Vector3f(p1).sub(p0).cross(new Vector3f(p2).sub(p0));
        float area = geometric.length();
        float longest = Math.max(p0.distanceSquared(p1), Math.max(p1.distanceSquared(p2), p2.distanceSquared(p0)));
        if (area < 1e-4f * longest || area < 1e-9f) return 0f;
        return geometric.dot(normal) / (area * normal.length());
    }

    private static List<Vector3f> walk(Random random, int count, float maxTurn, float bias, float planeJitter) {
        var path = new ArrayList<Vector3f>();
        var at = new Vector3f();
        float heading = 0f;
        for (int i = 0; i < count; i++) {
            path.add(new Vector3f(at));
            heading += (random.nextFloat() * 2f - 1f) * maxTurn + bias;
            float step = 0.02f + random.nextFloat() * 0.3f;
            at.add(step * (float) Math.cos(heading), step * (float) Math.sin(heading), (random.nextFloat() - 0.5f) * planeJitter);
        }
        return path;
    }

    @Test
    void randomPathsSeenHeadOnNeverFold() {
        var random = new Random(7);
        int trails = 0, clamped = 0;
        for (int run = 0; run < 3000; run++) {
            float maxTurn = (float) Math.toRadians(10 + random.nextInt(170));
            float bias = random.nextBoolean() ? 0f : (random.nextFloat() - 0.5f) * maxTurn;
            var path = walk(random, 4 + random.nextInt(40), maxTurn, bias, 0f);
            var widths = new float[path.size()];
            for (int i = 0; i < widths.length; i++) widths[i] = 0.02f + random.nextFloat() * 0.5f;
            var ribbon = build(path, widths, new Vector3f(0, 0, 1000));
            assertEquals(0, backward(ribbon), "run " + run);
            for (float side : ribbon.sides) {
                assertTrue(side >= 0f && side <= 1f, "run " + run + " side " + side);
                if (side < 1f) clamped++;
            }
            trails++;
        }
        assertTrue(clamped > trails, "the sample should exercise the clamp, clamped " + clamped);
    }

    @Test
    void randomPathsUnderPerspectiveNeverFold() {
        var random = new Random(11);
        for (int run = 0; run < 3000; run++) {
            float maxTurn = (float) Math.toRadians(10 + random.nextInt(170));
            float bias = random.nextBoolean() ? 0f : (random.nextFloat() - 0.5f) * maxTurn;
            var path = walk(random, 4 + random.nextInt(40), maxTurn, bias, 0.2f);
            var widths = new float[path.size()];
            for (int i = 0; i < widths.length; i++) widths[i] = 0.02f + random.nextFloat() * 0.5f;
            var camera = new Vector3f((random.nextFloat() - 0.5f) * 6f, (random.nextFloat() - 0.5f) * 6f, 3f + random.nextFloat() * 10f);
            assertEquals(0, backward(build(path, widths, camera)), "run " + run);
        }
    }

    /** Whatever way a section leans, a camera-facing ribbon never shows a triangle's back. */
    @Test
    void anyTangentAtAllNeverFolds() {
        var random = new Random(13);
        int pinched = 0;
        for (int run = 0; run < 2000; run++) {
            var path = walk(random, 4 + random.nextInt(30), (float) Math.toRadians(90), 0f, 0.2f);
            var widths = new float[path.size()];
            for (int i = 0; i < widths.length; i++) widths[i] = 0.02f + random.nextFloat() * 0.5f;
            var camera = new Vector3f((random.nextFloat() - 0.5f) * 6f, (random.nextFloat() - 0.5f) * 6f, 3f + random.nextFloat() * 10f);
            var ribbon = build(path, widths, camera, random, false);
            assertEquals(0, backward(ribbon), "run " + run);
            for (int i = 0; i < path.size(); i++) {
                if (ribbon.sides[2 * i] == 0f && ribbon.sides[2 * i + 1] == 0f) pinched++;
            }
        }
        assertTrue(pinched > 0, "the sample should lean some sections past their segments");
    }

    /**
     * A path coming at the camera: next to a segment foreshortened to almost nothing, the plain average leans the
     * section past it on screen and the point has to pinch shut. The on-screen bisector keeps it open.
     */
    @Test
    void aPathComingAtTheCameraKeepsItsWidth() {
        var random = new Random(5);
        int points = 0, pinched = 0, pinchedByAverage = 0;
        for (int run = 0; run < 2000; run++) {
            var path = towardCamera(random, 30);
            var widths = new float[path.size()];
            Arrays.fill(widths, 0.1f + random.nextFloat() * 0.3f);
            var camera = new Vector3f((random.nextFloat() - 0.5f) * 2f, (random.nextFloat() - 0.5f) * 2f, 6f + random.nextFloat() * 6f);
            var facing = build(path, widths, camera);
            var average = build(path, widths, camera, null, true);
            assertEquals(0, backward(facing), "run " + run);
            assertEquals(0, backward(average), "run " + run);
            pinched += pinched(facing);
            pinchedByAverage += pinched(average);
            points += path.size();
        }
        assertTrue(pinchedByAverage > 500, "control: the plain average pinches, " + pinchedByAverage + " of " + points);
        assertTrue(pinched <= 10, "pinched " + pinched + " of " + points + " (the plain average: " + pinchedByAverage + ")");
    }

    static List<Vector3f> towardCamera(Random random, int count) {
        var path = new ArrayList<Vector3f>();
        var at = new Vector3f();
        var direction = new Vector3f(1, 0, 0);
        for (int i = 0; i < count; i++) {
            path.add(new Vector3f(at));
            direction.add((random.nextFloat() - 0.5f) * 0.4f, (random.nextFloat() - 0.5f) * 0.4f, (random.nextFloat() - 0.5f) * 0.4f)
                    .normalize().add(0, 0, 0.6f).normalize();
            at.add(new Vector3f(direction).mul(0.05f + random.nextFloat() * 0.2f));
        }
        return path;
    }

    private static int pinched(Ribbon ribbon) {
        int pinched = 0;
        for (int i = 0; i < ribbon.a.size(); i++) {
            if (ribbon.sides[2 * i] == 0f && ribbon.sides[2 * i + 1] == 0f) pinched++;
        }
        return pinched;
    }

    @Test
    void straightAndGentlePathsKeepTheirFullWidth() {
        var path = new ArrayList<Vector3f>();
        for (int i = 0; i < 10; i++) path.add(new Vector3f(i * 0.1f, 0, 0));
        var widths = new float[10];
        Arrays.fill(widths, 0.3f);
        for (float side : build(path, widths, new Vector3f(0, 0, 50)).sides) assertEquals(1f, side);

        // a circle 10x wider than the ribbon
        path.clear();
        for (int i = 0; i < 24; i++) {
            double angle = i * Math.PI * 2 / 24;
            path.add(new Vector3f((float) Math.cos(angle) * 3f, (float) Math.sin(angle) * 3f, 0));
        }
        widths = new float[24];
        Arrays.fill(widths, 0.3f);
        for (float side : build(path, widths, new Vector3f(0, 0, 1000)).sides) assertEquals(1f, side);
    }

    @Test
    void aTightTurnGivesUpOnlyItsInside() {
        // a counter-clockwise circle half as wide as the ribbon: the inside closes up onto the middle
        var path = new ArrayList<Vector3f>();
        for (int i = 0; i < 12; i++) {
            double angle = i * Math.PI * 2 / 12;
            path.add(new Vector3f((float) Math.cos(angle) * 0.2f, (float) Math.sin(angle) * 0.2f, 0));
        }
        var widths = new float[12];
        Arrays.fill(widths, 0.4f);
        var ribbon = build(path, widths, new Vector3f(0, 0, 1000));
        assertEquals(0, backward(ribbon));
        for (int i = 1; i < 11; i++) {
            float inside = Math.min(ribbon.sides[2 * i], ribbon.sides[2 * i + 1]);
            float outside = Math.max(ribbon.sides[2 * i], ribbon.sides[2 * i + 1]);
            assertEquals(1f, outside, "point " + i);
            assertEquals(0.5f, inside, 1e-3f, "point " + i);
            var inner = ribbon.sides[2 * i] < 1f ? ribbon.a.get(i) : ribbon.b.get(i);
            assertEquals(0f, inner.length(), 1e-3f, "point " + i + " closes up on the centre");
        }
    }

    /**
     * Retracing the path exactly has no side to turn towards (the two directions cancelling used to make NaN): the
     * ribbon pinches to the turning point and both ways stay the right way up.
     */
    @Test
    void anExactHairpinPinches() {
        var path = new ArrayList<Vector3f>();
        for (int i = 0; i < 6; i++) path.add(new Vector3f(i * 0.1f, 0, 0));
        for (int i = 4; i >= 0; i--) path.add(new Vector3f(i * 0.1f, 0, 0));
        var widths = new float[path.size()];
        Arrays.fill(widths, 0.3f);
        var ribbon = build(path, widths, new Vector3f(0, 0, 10));
        for (int i = 0; i < path.size(); i++) {
            assertTrue(ribbon.a.get(i).isFinite() && ribbon.b.get(i).isFinite(), "point " + i);
        }
        assertEquals(0, backward(ribbon));
        assertEquals(0f, ribbon.a.get(5).distance(path.get(5)), 1e-6f);
        assertEquals(0f, ribbon.b.get(5).distance(path.get(5)), 1e-6f);
    }

    @Test
    void theHeadLooksBackOverItsReach() {
        // oldest first, as walkSpan sees it: a straight run along +x, then a point drifted just above the head
        var points = new Point[6];
        for (int i = 0; i < 5; i++) points[i] = point(i * 0.3f, 0);
        points[5] = point(1.2f, -0.01f);
        var camera = new Vector3f(0.6f, 0, 50);
        var chord = new Vector3f();
        // newest first: walking from the head towards the tail
        assertTrue(AraTrailParticleRenderer.headChord(points, 6, true, 0.5f, camera, chord));
        assertEquals(-1f, chord.x, 1e-3f, "the drifted last segment barely matters: " + chord);
        // the other way round: walking towards the head
        assertTrue(AraTrailParticleRenderer.headChord(reversed(points), 6, false, 0.5f, camera, chord));
        assertEquals(1f, chord.x, 1e-3f);
        // a trail shorter than the reach looks at its far end
        assertTrue(AraTrailParticleRenderer.headChord(points, 6, true, 100f, camera, chord));
        assertEquals(new Vector3f(-1.2f, 0.01f, 0).normalize().x, chord.x, 1e-4f);
        // nothing to see from straight above
        var stacked = new Point[]{point(0, 0), point(0, 0)};
        stacked[1].position.z = 1f;
        assertFalse(AraTrailParticleRenderer.headChord(stacked, 2, true, 0.5f, new Vector3f(0, 0, 10), chord));
    }

    private static Point point(float x, float y) {
        return new Point(new Vector3f(x, y, 0),
                new Vector3f(), new Vector3f(1, 0, 0), new Vector3f(0, 0, 1), new Vector4f(1), 1, x, 1);
    }

    private static <T> T[] reversed(T[] array) {
        var copy = array.clone();
        Collections.reverse(Arrays.asList(copy));
        return copy;
    }

    @Test
    void zeroWidthAndShortSpansAreLeftAlone() {
        var sides = new float[4];
        RibbonSides.scales(new float[]{0, 0, 0, 1, 0, 0}, new float[6], new float[]{0, 0, 1, 0, 0, 1}, 2, 0, sides);
        assertArrayEquals(new float[]{1, 1, 1, 1}, sides);
        sides = new float[]{0, 0};
        RibbonSides.scales(new float[3], new float[]{0, 1, 0}, new float[]{0, 0, 1}, 1, 1, sides);
        assertArrayEquals(new float[]{1, 1}, sides);
    }

    @Test
    void aNegativeWidthMirrorsTheSidesInsteadOfPinchingEverything() {
        var random = new Random(3);
        for (int run = 0; run < 500; run++) {
            int n = 3 + random.nextInt(20);
            float[] positions = new float[3 * n], offsets = new float[3 * n], mirrored = new float[3 * n], normals = new float[3 * n];
            for (int i = 0; i < 3 * n; i++) {
                positions[i] = random.nextFloat() * 2;
                offsets[i] = (random.nextFloat() - 0.5f) * 0.6f;
                mirrored[i] = -offsets[i];
                normals[i] = i % 3 == 2 ? 1 : 0;
            }
            float[] sides = new float[2 * n], flipped = new float[2 * n];
            RibbonSides.scales(positions, offsets, normals, n, 1, sides);
            RibbonSides.scales(positions, mirrored, normals, n, -1, flipped);
            for (int k = 0; k < n; k++) {
                assertEquals(sides[2 * k], flipped[2 * k + 1], "run " + run + " point " + k);
                assertEquals(sides[2 * k + 1], flipped[2 * k], "run " + run + " point " + k);
            }
        }
        float[] straight = {0, 0, 0, 1, 0, 0, 2, 0, 0}, across = {0, 0.5f, 0, 0, 0.5f, 0, 0, 0.5f, 0}, view = {0, 0, 1, 0, 0, 1, 0, 0, 1};
        var sides = new float[6];
        RibbonSides.scales(straight, across, view, 3, -1, sides);
        assertArrayEquals(new float[]{1, 1, 1, 1, 1, 1}, sides);
        // the same ribbon taken the wrong way round has every section inverted
        RibbonSides.scales(straight, across, view, 3, 1, sides);
        assertArrayEquals(new float[6], sides);
    }
}
