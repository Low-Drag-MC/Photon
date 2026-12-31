package com.lowdragmc.photon.client.collision;

import com.lowdragmc.photon.client.physics.RigidShape;
import com.lowdragmc.photon.client.vfx.data.volume.DistanceBaker;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import java.util.Random;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class SurfaceTest {
    private static final double TOLERANCE = 1e-7;
    private static final float[] CUBE = {-1, -1, -1, 1, -1, -1, -1, 1, -1, 1, 1, -1, -1, -1, 1, 1, -1, 1, -1, 1, 1, 1, 1, 1};

    private static float[] ball(int count, long seed) {
        var random = new Random(seed);
        var points = new float[count * 3];
        for (int i = 0; i < count; i++) {
            var at = new Vector3f((float) random.nextGaussian(), (float) random.nextGaussian(), (float) random.nextGaussian()).normalize();
            points[i * 3] = at.x * 2;
            points[i * 3 + 1] = at.y + 3;
            points[i * 3 + 2] = at.z;
        }
        return points;
    }

    /** Boxes one after the other, each from its first three numbers to the next three. */
    private static float[] boxes(float... bounds) {
        var corners = new FloatArrayList();
        int[] order = {0, 2, 3, 0, 3, 1, 4, 5, 7, 4, 7, 6, 0, 1, 5, 0, 5, 4, 2, 6, 7, 2, 7, 3, 0, 4, 6, 0, 6, 2, 1, 3, 7, 1, 7, 5};
        for (int box = 0; box < bounds.length; box += 6) {
            for (int corner : order) for (int axis = 0; axis < 3; axis++) corners.add(bounds[box + axis + ((corner >> axis & 1) != 0 ? 3 : 0)]);
        }
        return corners.toFloatArray();
    }

    /** Level, seen from above, with hills if it is not flat. */
    private static float[] ground(int cells, float cell, float hills) {
        var corners = new FloatArrayList();
        for (int z = 0; z < cells; z++) {
            for (int x = 0; x < cells; x++) {
                for (int corner : new int[]{0, 2, 1, 1, 2, 3}) {
                    float px = (x + (corner & 1)) * cell, pz = (z + (corner >> 1)) * cell;
                    corners.add(px);
                    corners.add((float) (Math.sin(px) * Math.cos(pz)) * hills);
                    corners.add(pz);
                }
            }
        }
        return corners.toFloatArray();
    }

    private static FieldSurface field(float[] corners, int resolution) {
        return new FieldSurface(DistanceBaker.bakeSolid(corners, resolution));
    }

    @Test
    void theHullOfACubeHasItsSixSides() {
        var points = new FloatArrayList(CUBE);
        // in the middle of it, of a side and of an edge, and one twice
        for (float number : new float[]{0, 0, 0, 1, 0, 0, 1, 1, 0, -1, -1, -1}) points.add(number);
        var hull = HullSurface.of(points.toFloatArray());
        assertEquals(6, hull.sideCount());
        assertEquals(-1, hull.distance(0, 0, 0), 1e-6);
        assertEquals(0.5, hull.distance(1.5, 0.2, -0.3), 1e-6);
        assertEquals(-0.25, hull.distance(0.2, -0.75, 0.3), 1e-6);
    }

    @Test
    void aHullIsMetWhereTheBoxLikeItIs() {
        var hull = HullSurface.of(CUBE);
        var random = new Random(3);
        BoxCast.Hit a = new BoxCast.Hit(), b = new BoxCast.Hit();
        int hits = 0;
        for (int i = 0; i < 20000; i++) {
            double x = random.nextDouble(-3, 3), y = random.nextDouble(-3, 3), z = random.nextDouble(-3, 3);
            double dx = random.nextDouble(-4, 4), dy = random.nextDouble(-4, 4), dz = random.nextDouble(-4, 4), r = random.nextDouble(0.5);
            boolean box = BoxCast.boxVsBox(x, y, z, r, r, r, dx, dy, dz, -1, -1, -1, 1, 1, 1, TOLERANCE, TOLERANCE, TOLERANCE, a);
            assertEquals(box, hull.cast(x, y, z, r, dx, dy, dz, TOLERANCE, b), "ball " + i);
            if (!box) continue;
            hits++;
            assertEquals(a.t, b.t, 1e-6);
            assertEquals(1, a.nx * b.nx + a.ny * b.ny + a.nz * b.nz, 1e-6);
        }
        assertTrue(hits > 2000, hits + " hits");
    }

    @Test
    void aHullHasAllOfItsPointsAndNothingBeyondThem() {
        for (int count : new int[]{4, 5, 12, 40, 128}) {
            var points = ball(count, count);
            var hull = HullSurface.of(points);
            var random = new Random(count);
            for (int i = 0; i < count; i++) {
                double away = hull.distance(points[i * 3] - hull.middle().x, points[i * 3 + 1] - hull.middle().y, points[i * 3 + 2] - hull.middle().z);
                assertEquals(0, away, 1e-4, "corner " + i + " of " + count);
            }
            for (int i = 0; i < 5000; i++) {
                var way = new Vector3d(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).normalize();
                double most = Double.NEGATIVE_INFINITY;
                var farthest = new Vector3d();
                for (int p = 0; p < count; p++) {
                    var at = new Vector3d(points[p * 3], points[p * 3 + 1], points[p * 3 + 2]).sub(hull.middle());
                    if (at.dot(way) > most) {
                        most = at.dot(way);
                        farthest.set(at);
                    }
                }
                farthest.fma(1e-3, way);
                assertTrue(hull.distance(farthest.x, farthest.y, farthest.z) > 0, count + " points, " + way);
            }
        }
    }

    @Test
    void theHullOfAsManyPointsAsThereMayBeIsQuick() {
        var points = ball(128, 1);
        HullSurface.of(points);
        long before = System.nanoTime();
        for (int i = 0; i < 10; i++) HullSurface.of(points);
        double each = (System.nanoTime() - before) / 1e7;
        assertTrue(each < 60, each + " ms");
    }

    @Test
    void aBallInsideAHullGetsOutTheShortestWay() {
        var hull = HullSurface.of(CUBE);
        var hit = new BoxCast.Hit();
        assertEquals(0.35, hull.separation(0.75, 0.1, 0, 0.1, TOLERANCE, hit), 1e-6);
        assertEquals(1, hit.nx, 1e-6);
        assertEquals(0, hull.separation(1.2, 0, 0, 0.1, TOLERANCE, hit), "it does not touch");
        assertFalse(hull.cast(0.5, 0, 0, 0.1, 1, 0, 0, TOLERANCE, hit), "what is deep inside meets nothing");
    }

    @Test
    void aMeshIsMetWhereItIsAndNotInItsNotch() {
        // an L: a floor two wide, and a wall on its left half
        var mesh = field(boxes(0, 0, 0, 2, 0.5f, 1, 0, 0.5f, 0, 0.5f, 2, 1), 64);
        var hit = new BoxCast.Hit();
        double mx = mesh.middle().x, my = mesh.middle().y, mz = mesh.middle().z;
        assertTrue(mesh.cast(1.5 - mx, 1.8 - my, 0.5 - mz, 0.1, 0, -3, 0, TOLERANCE, hit));
        assertEquals(1.2 / 3, hit.t, 0.003);
        assertEquals(1, hit.ny, 1e-3);
        assertTrue(mesh.cast(1.5 - mx, 1.2 - my, 0.5 - mz, 0.1, -3, 0, 0, TOLERANCE, hit));
        assertEquals(0.9 / 3, hit.t, 0.003);
        assertEquals(1, hit.nx, 1e-3);
        assertFalse(mesh.cast(1.5 - mx, 1.2 - my, 0.5 - mz, 0.1, 0.4, 0.5, 0, TOLERANCE, hit), "the notch is empty");
        assertEquals(0.4, mesh.distance(0.9 - mx, 1.2 - my, 0.5 - mz), 0.02);
        var closest = new double[3];
        mesh.closestPoint(0.9 - mx, 1.2 - my, 0.5 - mz, closest);
        assertEquals(0.5 - mx, closest[0], 0.02);
    }

    @Test
    void whatIsFarFromAMeshIsNeverCloserThanItSays() {
        var mesh = field(boxes(-1, -0.2f, -0.6f, 1, 0.2f, 0.6f), 48);
        var random = new Random(5);
        for (int i = 0; i < 20000; i++) {
            double x = random.nextDouble(-6, 6), y = random.nextDouble(-6, 6), z = random.nextDouble(-6, 6);
            double ox = Math.max(Math.abs(x) - 1, 0), oy = Math.max(Math.abs(y) - 0.2, 0), oz = Math.max(Math.abs(z) - 0.6, 0);
            double real = Math.sqrt(ox * ox + oy * oy + oz * oz), said = mesh.distance(x, y, z);
            if (real > 0) assertTrue(said <= real + 0.01 && said > real * 0.7 - 0.01, said + " for " + real);
        }
    }

    @Test
    void aBallWhoseSeamIsAHairOffIsSolid() {
        var corners = new FloatArrayList();
        int rings = 24;
        for (int i = 0; i < rings; i++) {
            for (int j = 0; j < 2 * rings; j++) {
                for (int corner : new int[]{0, 1, 2, 1, 3, 2}) {
                    double down = Math.PI * (i + (corner & 1)) / rings, around = -Math.PI * (j + (corner >> 1)) / rings;
                    corners.add((float) (2 * Math.sin(down) * Math.cos(around)));
                    corners.add((float) (2 * Math.cos(down)));
                    corners.add((float) (2 * Math.sin(down) * Math.sin(around)));
                }
            }
        }
        var field = field(corners.toFloatArray(), 48);
        // between eight places, none of which is quite in the middle
        assertEquals(-2, field.distance(0, 0, 0), 0.1);
        assertEquals(0.1, field.distance(0, 2.1, 0), 0.03);
    }

    @Test
    void nothingFallsThroughAPlateThatIsThinnerThanTheGridCanTell() {
        var plate = field(boxes(-3, 0, -3, 3, 0.02f, 3), 32);
        var random = new Random(7);
        var hit = new BoxCast.Hit();
        for (int i = 0; i < 5000; i++) {
            double x = random.nextDouble(-2.8, 2.8), z = random.nextDouble(-2.8, 2.8);
            assertTrue(plate.cast(x, 2, z, 0, random.nextDouble(-0.3, 0.3), -4, random.nextDouble(-0.3, 0.3), TOLERANCE, hit), x + ", " + z);
            assertEquals(2 / 4.0, hit.t, 0.04);
            assertTrue(hit.ny > 0.7, "it faces up: " + hit.ny);
        }
    }

    @Test
    void theGroundIsWhereItIsFromAboveAndALittleThick() {
        var ground = field(ground(32, 0.25f, 0), 64);
        double y = ground.middle().y, half = 4;
        var hit = new BoxCast.Hit();
        var random = new Random(9);
        for (int i = 0; i < 5000; i++) {
            double x = random.nextDouble(-half + 0.1, half - 0.1), z = random.nextDouble(-half + 0.1, half - 0.1);
            assertTrue(ground.cast(x, 1 - y, z, 0.1, 0, -2, 0, TOLERANCE, hit));
            assertEquals(0.45, hit.t, 0.003);
            assertEquals(1, hit.ny, 1e-3);
            assertTrue(ground.cast(x, -2 - y, z, 0.1, 0, 3, 0, TOLERANCE, hit), "and from below");
            assertTrue(hit.ny < -0.9 && hit.t * 3 - 2 > -0.6, "it is no deeper than it has to be: " + hit.t);
        }
    }

    @Test
    void hillsAreFollowed() {
        var corners = ground(64, 0.125f, 0.6f);
        var ground = field(corners, 96);
        var hit = new BoxCast.Hit();
        var random = new Random(11);
        for (int i = 0; i < 3000; i++) {
            double x = random.nextDouble(0.2, 7.8), z = random.nextDouble(0.2, 7.8);
            assertTrue(ground.cast(x - ground.middle().x, 2 - ground.middle().y, z - ground.middle().z, 0, 0, -4, 0, TOLERANCE, hit));
            assertEquals(Math.sin(x) * Math.cos(z) * 0.6, 2 - hit.t * 4, 0.02);
        }
    }

    @Test
    void aBallStaysOnWhatItLandedOn() {
        for (var surface : new Surface[]{HullSurface.of(CUBE), field(boxes(-1, -1, -1, 1, 1, 1), 40), field(ground(16, 0.25f, 0.1f), 64)}) {
            double x = 0.1, y = 2, z = -0.2, r = 0.1;
            var hit = new BoxCast.Hit();
            double lowest = Double.POSITIVE_INFINITY;
            for (int step = 0; step < 400; step++) {
                double depth = surface.separation(x, y, z, r, TOLERANCE, hit);
                x += hit.nx * depth;
                y += hit.ny * depth;
                z += hit.nz * depth;
                double dx = 0.001, dy = -0.05, dz = 0.0005;
                for (int slide = 0; slide < 3; slide++) {
                    if (!surface.cast(x, y, z, r, dx, dy, dz, TOLERANCE, hit)) {
                        x += dx;
                        y += dy;
                        z += dz;
                        break;
                    }
                    x += dx * hit.t;
                    y += dy * hit.t;
                    z += dz * hit.t;
                    double into = dx * hit.nx + dy * hit.ny + dz * hit.nz;
                    dx = (dx - into * hit.nx) * (1 - hit.t);
                    dy = (dy - into * hit.ny) * (1 - hit.t);
                    dz = (dz - into * hit.nz) * (1 - hit.t);
                }
                if (step > 60) lowest = Math.min(lowest, surface.distance(x, y, z));
            }
            assertTrue(lowest > r - 0.01, surface.getClass().getSimpleName() + " lets it sink to " + lowest);
        }
    }

    @Test
    void aBallSlidesAlongACornerWithoutGoingIn() {
        var field = field(boxes(0, 0, 0, 2, 0.5f, 6, 0, 0.5f, 0, 0.5f, 2, 6), 128);
        var middle = field.middle();
        var hit = new BoxCast.Hit();
        var random = new Random(8);
        for (int i = 0; i < 300; i++) {
            var at = new Vector3d(0.6 + random.nextDouble() * 0.5, 0.6 + random.nextDouble() * 0.5, 0.3).sub(middle.x, middle.y, middle.z);
            var speed = new Vector3d(-random.nextDouble() * 5, -random.nextDouble() * 5, 1 + random.nextDouble() * 9);
            for (int step = 0; step < 20 && at.z < 2.5; step++) {
                speed.add(-0.35, -0.35, 0);
                double left = 0.05;
                for (int contact = 0; contact < 4 && left > 0; contact++) {
                    if (!field.cast(at.x, at.y, at.z, 0.1, speed.x * left, speed.y * left, speed.z * left, TOLERANCE, hit)) {
                        at.fma(left, speed);
                        break;
                    }
                    at.fma(left * hit.t, speed);
                    left *= 1 - hit.t;
                    var normal = new Vector3d(hit.nx, hit.ny, hit.nz);
                    speed.fma(-Math.min(0, speed.dot(normal)), normal);
                }
                double away = field.distance(at.x, at.y, at.z);
                assertTrue(away > 0.1 - 0.02, "ball " + i + " in step " + step + " is " + away + " away at " + at);
            }
        }
    }

    @Test
    void aSurfaceTurnsAndMovesWithItsTarget() {
        // the side to +x looks up after a quarter turn about z
        var shape = new RigidShape(7, "body", new Vector3d(100, 50, 0), new Quaternionf().rotateZ((float) Math.PI / 2), new Vector3f(1), 0, HullSurface.of(boxes(-2, -1, -1, 2, 1, 1)),
                new Vector3f(0, 20, 0), new Vector3f());
        var target = shape.target();
        assertEquals(1, target.my, 1e-6, "a block in a tick");
        var hit = new BoxCast.Hit();
        assertTrue(target.cast(100.5, 54, 0, 0.5, 0, -3, 0, TOLERANCE, hit));
        assertEquals(1.5 / 3, hit.t, 1e-5);
        assertEquals(1, hit.ny, 1e-6);
        assertFalse(target.cast(101.8, 54, 0, 0.5, 0, -3, 0, TOLERANCE, hit), "it is narrow now");
        assertEquals(1, target.separation(100, 51.5, 0, 0.5, TOLERANCE, hit), 1e-5);
        assertTrue(target.contains(100, 51.9, 0, 0));
        assertFalse(target.contains(101.9, 50, 0, 0));
        assertTrue(target.intersectsSweep(98, 50, 0, 102, 50, 0, 0));
        var local = new double[3];
        assertTrue(target.toLocal(100, 52, 0, local), "for what is stuck to it");
        assertEquals(2, local[0], 1e-6);
    }

    @Test
    void theShapesOfABodyBecomeWhatTheyAre() {
        var none = new Vector3f();
        var ball = new RigidShape(1, "body", new Vector3d(), new Quaternionf(), new Vector3f(), 0.5f, null, none, none).target();
        var pill = new RigidShape(2, "body", new Vector3d(), new Quaternionf().rotateX((float) Math.PI / 2), new Vector3f(0, 1, 0), 0.5f, null, none, none).target();
        var crate = new RigidShape(3, "body", new Vector3d(), new Quaternionf(), new Vector3f(1, 2, 3), 0, null, none, none).target();
        assertEquals(ColliderTarget.Shape.CAPSULE, ball.shape);
        assertTrue(ball.contains(0, 0.49, 0, 0) && !ball.contains(0, 0.51, 0, 0));
        assertTrue(pill.contains(0, 0, 1.4, 0) && !pill.contains(0, 1.4, 0, 0));
        assertTrue(crate.shape == ColliderTarget.Shape.BOX && crate.contains(0, 1.9, 2.9, 0) && !crate.contains(1.1, 0, 0, 0));
        assertTrue(ball.index != pill.index && pill.index != crate.index);
        for (var target : new ColliderTarget[]{ball, pill, crate}) assertEquals(target.index, target.index * 4 >> 2, "it fits into an identity");
    }
}
