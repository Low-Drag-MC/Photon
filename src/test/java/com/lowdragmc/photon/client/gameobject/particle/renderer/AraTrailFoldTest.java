package com.lowdragmc.photon.client.gameobject.particle.renderer;

import com.lowdragmc.photon.client.gameobject.particle.aratrail.AraTrailParticle.Point;
import com.lowdragmc.photon.client.gameobject.particle.aratrail.ElasticArray;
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
        return build(path, widths, camera, null, false, 0);
    }

    /**
     * With {@code leaning}, each point's tangent is replaced by an arbitrary direction; with {@code average}, it is the
     * plain average of the two directions, as the other alignments take it; with a {@code chordReach}, the newest
     * points' tangents turn toward the chord over that much trail while the points stay where they are (as walkSpan
     * once did).
     */
    private static Ribbon build(List<Vector3f> path, float[] widths, Vector3f camera, Random leaning, boolean average,
                                float chordReach) {
        int n = path.size();
        float[] positions = new float[3 * n], offsets = new float[3 * n], normals = new float[3 * n];
        var normalList = new ArrayList<Vector3f>();
        var chord = chordReach > 0 ? screenChord(path, chordReach, camera) : null;
        float fromHead = 0;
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
            if (chord != null) {
                fromHead = 0;
                for (int j = n - 1; j > i; j--) fromHead += path.get(j).distance(path.get(j - 1));
                if (fromHead < chordReach) tangent.mul(fromHead / chordReach).fma(1 - fromHead / chordReach, chord);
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

    /** The newest point's section, normalized. */
    private static Vector3f tip(Ribbon ribbon) {
        return new Vector3f(ribbon.a.getLast()).sub(ribbon.b.getLast()).normalize();
    }

    /** From the point {@code reach} back from the newest (last) one to the newest, as seen from the camera, normalized. */
    private static Vector3f screenChord(List<Vector3f> path, float reach, Vector3f camera) {
        var head = path.getLast();
        var at = new Vector3f(path.getFirst());
        float travelled = 0;
        for (int j = path.size() - 1; j > 0; j--) {
            float segment = path.get(j).distance(path.get(j - 1));
            if (travelled + segment >= reach) {
                at.set(path.get(j)).lerp(path.get(j - 1), (reach - travelled) / segment);
                break;
            }
            travelled += segment;
        }
        var chord = new Vector3f(head).sub(at);
        var view = new Vector3f(camera).sub(head).normalize();
        return chord.sub(new Vector3f(view).mul(chord.dot(view))).normalize();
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
            var ribbon = build(path, widths, camera, random, false, 0);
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
            var average = build(path, widths, camera, null, true, 0);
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
    void theHeadIsEasedOntoItsChordOverItsReach() {
        // oldest first, as walkSpan sees it: a straight run along +x, then the newest point drifted below its neighbour
        var points = new Point[7];
        for (int i = 0; i < 6; i++) points[i] = point(i * 0.3f, 0);
        points[6] = point(1.55f, -0.05f);
        var originals = points.clone();
        var trail = span(points);
        AraTrailParticleRenderer.easeHeadOntoChord(trail, true, 0.5f);
        var data = trail.getData();
        // the head, and everything past the reach, are the very same points
        for (int i : new int[]{0, 1, 2, 3, 6}) assertSame(originals[i], data[i], "point " + i);
        // inside the reach, copies pulled toward the chord from the head to the point 0.5 along, 1 - (s / 0.5)² of the way
        var head = new Vector3f(1.55f, -0.05f, 0);
        float first = head.distance(1.5f, 0, 0);
        var far = new Vector3f(1.2f - (0.5f - first - 0.3f), 0, 0);
        var expected = new Vector3f[7];
        float s = 0;
        for (int i = 5; i >= 4; i--) {
            s += i == 5 ? first : 0.3f;
            assertNotSame(originals[i], data[i]);
            assertEquals(new Vector3f(i * 0.3f, 0, 0), originals[i].position, "the simulated point is left alone");
            var onChord = new Vector3f(head).lerp(far, s / 0.5f);
            expected[i] = new Vector3f(i * 0.3f, 0, 0).lerp(onChord, 1 - (s / 0.5f) * (s / 0.5f));
            assertEquals(0f, data[i].position.distance(expected[i]), 1e-5f, data[i].position + " vs " + expected[i]);
            assertSame(originals[i].tangent, data[i].tangent);
            assertEquals(originals[i].texcoord, data[i].texcoord);
            assertEquals(originals[i].life, data[i].life);
        }

        // the same trail walked the other way round
        var reversed = span(reversed(originals));
        AraTrailParticleRenderer.easeHeadOntoChord(reversed, false, 0.5f);
        assertEquals(0f, reversed.getData()[1].position.distance(expected[5]), 1e-5f);
        assertEquals(0f, reversed.getData()[2].position.distance(expected[4]), 1e-5f);
        assertSame(originals[3], reversed.getData()[3]);

        // shorter than the reach: eased onto the line to its far end, which stays
        var shortTrail = span(new Point[]{point(0, 0), point(0.1f, 0.05f), point(0.2f, 0)});
        AraTrailParticleRenderer.easeHeadOntoChord(shortTrail, true, 5f);
        var eased = shortTrail.getData()[1].position;
        assertEquals(0f, eased.distance(0.1f, 0.0125f, 0), 1e-5f, "halfway along, pulled 3/4 of the way onto the line: " + eased);

        // nothing to reach over
        var untouched = span(originals.clone());
        AraTrailParticleRenderer.easeHeadOntoChord(untouched, true, 0f);
        AraTrailParticleRenderer.easeHeadOntoChord(untouched, true, Float.NaN);
        assertArrayEquals(originals, Arrays.copyOf(untouched.getData(), untouched.size()));
    }

    /**
     * A head that zig-zags over less than the ribbon's width (the newest points drifting about on physics) has no
     * direction to face the camera across: framed as it lies, its tip swings round with the zig-zag. Turning its
     * sections toward the chord while the points stay put leans them past the zig-zag's own segments, which pinch shut,
     * in a different place every frame; eased onto the chord the head faces across the chord, keeps its width, and still
     * nothing folds.
     */
    @Test
    void aHeadCurlingInsideItsWidthKeepsItsWidth() {
        var random = new Random(17);
        int pinchedTurnedOnly = 0, swungAsItLies = 0;
        for (int run = 0; run < 500; run++) {
            var path = new ArrayList<Vector3f>();
            for (int i = 0; i < 12; i++) path.add(new Vector3f(i * 0.25f, 0, 0));
            var at = new Vector3f(path.getLast());
            for (int i = 0; i < 5; i++) {
                at.add(0.02f + (random.nextFloat() - 0.5f) * 0.06f, (random.nextFloat() - 0.5f) * 0.06f, (random.nextFloat() - 0.5f) * 0.06f);
                path.add(new Vector3f(at));
            }
            var widths = new float[path.size()];
            Arrays.fill(widths, 0.4f);
            var camera = new Vector3f((random.nextFloat() - 0.5f) * 4f, (random.nextFloat() - 0.5f) * 4f, 4f + random.nextFloat() * 6f);
            var chord = screenChord(path, 0.4f, camera);
            if (Math.abs(tip(build(path, widths, camera)).dot(chord)) > 0.5f) swungAsItLies++;
            var turnedOnly = build(path, widths, camera, null, false, 0.4f);
            assertEquals(0, backward(turnedOnly), "run " + run);
            pinchedTurnedOnly += pinched(turnedOnly);

            var points = new Point[path.size()];
            for (int i = 0; i < points.length; i++) points[i] = point(path.get(i));
            var trail = span(points);
            AraTrailParticleRenderer.easeHeadOntoChord(trail, true, 0.4f);
            var eased = new ArrayList<Vector3f>();
            for (int i = 0; i < trail.size(); i++) eased.add(trail.getData()[i].position);
            var ribbon = build(eased, widths, camera);
            assertEquals(0, backward(ribbon), "run " + run);
            assertEquals(0, pinched(ribbon), "run " + run);
            assertEquals(0f, tip(ribbon).dot(chord), 0.05f, "run " + run + ": the tip faces across the chord");
        }
        assertTrue(swungAsItLies > 100, "control: framed as it lies the tip swings off the chord, " + swungAsItLies);
        assertTrue(pinchedTurnedOnly > 100, "control: turned toward the chord in place the curl pinches, " + pinchedTurnedOnly);
    }

    @Test
    void aShrinkingEndSegmentGivesUpItsSayInTheTurn() {
        var end = new Vector3f(0, 1, 0);
        var other = new Vector3f(1, 0, 0);
        AraTrailParticleRenderer.shortEnd(end, other, 1.5f);
        assertEquals(new Vector3f(0, 1, 0), end, "as long as the segment after: its own direction");
        AraTrailParticleRenderer.shortEnd(end, other, 0.5f);
        assertEquals(0f, end.distance(new Vector3f(1, 1, 0).normalize()), 1e-6f);
        end.set(0, 1, 0);
        AraTrailParticleRenderer.shortEnd(end, other, 0f);
        assertEquals(other, end, "gone: the segment after decides");
        end.set(-1, 0, 0);
        AraTrailParticleRenderer.shortEnd(end, other, 0.5f);
        assertEquals(other, end, "straight back on itself, halfway: the segment after decides");
        end.set(0, 1, 0);
        AraTrailParticleRenderer.shortEnd(end, other, Float.NaN);
        assertEquals(new Vector3f(0, 1, 0), end);
    }

    @Test
    void aPointWithItsNeighbourLyingOnItLooksPastIt() {
        Point[] data = {point(0, 0), point(0.001f, 0), point(0.5f, 0.5f), point(1, 0)};
        var dest = new Vector3f();
        assertTrue(AraTrailParticleRenderer.awayTo(data, data.length, 0, 1, dest));
        assertEquals(0f, dest.distance(new Vector3f(1, 1, 0).normalize()), 1e-6f);
        assertTrue(AraTrailParticleRenderer.awayTo(data, data.length, 2, -1, dest));
        assertEquals(0f, dest.distance(new Vector3f(0.001f - 0.5f, -0.5f, 0).normalize()), 1e-6f);
        dest.set(7, 7, 7);
        assertFalse(AraTrailParticleRenderer.awayTo(data, data.length, 1, -1, dest), "only a point lying on it that way");
        assertFalse(AraTrailParticleRenderer.awayTo(data, data.length, 3, 1, dest), "the end");
        assertEquals(new Vector3f(7, 7, 7), dest);
    }

    private static ElasticArray<Point> span(Point[] points) {
        var span = new ElasticArray<>(Point.class);
        for (var point : points) span.add(point);
        return span;
    }

    private static Point point(Vector3f position) {
        return new Point(new Vector3f(position), new Vector3f(), new Vector3f(1, 0, 0), new Vector3f(0, 0, 1), new Vector4f(1), 1, position.x, 1);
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
