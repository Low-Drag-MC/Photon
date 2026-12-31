package com.lowdragmc.photon.client.collision;

import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import java.nio.ByteBuffer;
import org.joml.Vector3f;

/** Everything behind a number of planes: the hull of some points, and the box around it, which cuts off what a sphere's radius adds at sharp corners. */
public final class HullSurface implements Surface {
    private static final double STATIC = 1e-12;
    /** The cosine of the angle between two sides that are as good as one. */
    private static final double SAME = 1 - 1e-5;

    private final Vector3f middle;
    private final Vector3f half;
    /** Of each its normal, and how far along that it is. */
    private final double[] sides;

    private HullSurface(Vector3f middle, Vector3f half, double[] sides) {
        this.middle = middle;
        this.half = half;
        this.sides = sides;
    }

    /** @param points x, y and z of each; those inside do no harm */
    public static HullSurface of(float[] points) {
        var min = new Vector3f(Float.POSITIVE_INFINITY);
        var max = new Vector3f(Float.NEGATIVE_INFINITY);
        for (int i = 0; i + 2 < points.length; i += 3) {
            min.min(new Vector3f(points[i], points[i + 1], points[i + 2]));
            max.max(new Vector3f(points[i], points[i + 1], points[i + 2]));
        }
        var middle = min.add(max, new Vector3f()).mul(0.5f);
        var half = max.sub(min, new Vector3f()).mul(0.5f);
        var around = new double[points.length / 3 * 3];
        for (int i = 0; i < around.length; i++) around[i] = (double) points[i] - middle.get(i % 3);
        var sides = new DoubleArrayList();
        double small = Math.max(half.length() * 1e-5, 1e-9);
        for (int a = 0; a < around.length; a += 3) {
            for (int b = a + 3; b < around.length; b += 3) edge(around, a, b, small, sides);
        }
        for (int axis = 0; axis < 3; axis++) {
            add(sides, around, axis == 0 ? 1 : 0, axis == 1 ? 1 : 0, axis == 2 ? 1 : 0, small);
            add(sides, around, axis == 0 ? -1 : 0, axis == 1 ? -1 : 0, axis == 2 ? -1 : 0, small);
        }
        return new HullSurface(middle, half, sides.toDoubleArray());
    }

    /**
     * The two sides that meet between two points. Looking along the line through them, all others are on one half of what
     * is around it if it is an edge, and the outermost of them are on those sides.
     */
    private static void edge(double[] points, int a, int b, double small, DoubleArrayList sides) {
        double ex = points[b] - points[a], ey = points[b + 1] - points[a + 1], ez = points[b + 2] - points[a + 2];
        double length = Math.sqrt(ex * ex + ey * ey + ez * ez);
        if (length < small) return;
        ex /= length;
        ey /= length;
        ez /= length;
        boolean flat = Math.abs(ey) > 0.7;
        double ux = flat ? 0 : -ez, uy = flat ? ez : 0, uz = flat ? -ey : ex;
        double norm = Math.sqrt(ux * ux + uy * uy + uz * uz);
        ux /= norm;
        uy /= norm;
        uz /= norm;
        double vx = ey * uz - ez * uy, vy = ez * ux - ex * uz, vz = ex * uy - ey * ux;
        boolean begun = false;
        double firstX = 0, firstY = 0, least = 0, most = 0, leastX = 0, leastY = 0, mostX = 0, mostY = 0;
        for (int c = 0; c < points.length; c += 3) {
            if (c == a || c == b) continue;
            double ox = points[c] - points[a], oy = points[c + 1] - points[a + 1], oz = points[c + 2] - points[a + 2];
            double x = ox * ux + oy * uy + oz * uz, y = ox * vx + oy * vy + oz * vz;
            double away = Math.sqrt(x * x + y * y);
            if (away < small) continue;
            x /= away;
            y /= away;
            if (!begun) {
                begun = true;
                firstX = leastX = mostX = x;
                firstY = leastY = mostY = y;
                continue;
            }
            double angle = angle(x * firstX + y * firstY, firstX * y - firstY * x);
            if (angle < least) {
                least = angle;
                leastX = x;
                leastY = y;
            } else if (angle > most) {
                most = angle;
                mostX = x;
                mostY = y;
            }
            if (most - least > 2 + 1e-4) return;
        }
        if (!begun) return;
        add(sides, points, -mostY * ux + mostX * vx, -mostY * uy + mostX * vy, -mostY * uz + mostX * vz, small);
        add(sides, points, leastY * ux - leastX * vx, leastY * uy - leastX * vy, leastY * uz - leastX * vz, small);
    }

    /** Grows with the angle, by 2 for half a turn. */
    private static double angle(double cos, double sin) {
        double part = sin / (Math.abs(cos) + Math.abs(sin));
        return cos >= 0 ? part : sin >= 0 ? 2 - part : -2 - part;
    }

    private static void add(DoubleArrayList sides, double[] points, double x, double y, double z, double small) {
        double far = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < points.length; i += 3) far = Math.max(far, points[i] * x + points[i + 1] * y + points[i + 2] * z);
        for (int i = 0; i < sides.size(); i += 4) {
            if (sides.getDouble(i) * x + sides.getDouble(i + 1) * y + sides.getDouble(i + 2) * z > SAME && Math.abs(sides.getDouble(i + 3) - far) < 10 * small) return;
        }
        sides.add(x);
        sides.add(y);
        sides.add(z);
        sides.add(far);
    }

    public int sideCount() {
        return sides.length / 4;
    }

    @Override
    public Vector3f middle() {
        return middle;
    }

    @Override
    public Vector3f half() {
        return half;
    }

    private double before(int side, double x, double y, double z) {
        return sides[side] * x + sides[side + 1] * y + sides[side + 2] * z - sides[side + 3];
    }

    /** Which of the planes the place is the farthest in front of, or the least behind. */
    private int foremost(double x, double y, double z) {
        int foremost = 0;
        double most = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < sides.length; i += 4) {
            double before = before(i, x, y, z);
            if (before > most) {
                most = before;
                foremost = i;
            }
        }
        return foremost;
    }

    @Override
    public double distance(double x, double y, double z) {
        return before(foremost(x, y, z), x, y, z);
    }

    @Override
    public boolean cast(double px, double py, double pz, double r, double dx, double dy, double dz, double tol, BoxCast.Hit out) {
        double enter = -1, leave = Double.POSITIVE_INFINITY;
        int met = -1;
        for (int i = 0; i < sides.length; i += 4) {
            double outside = before(i, px, py, pz) - r;
            double toward = -(sides[i] * dx + sides[i + 1] * dy + sides[i + 2] * dz);
            if (outside >= -tol) {
                if (toward <= STATIC) return false;
                double time = Math.max(outside, 0) / toward;
                if (time > enter) {
                    enter = time;
                    met = i;
                }
            } else if (toward < 0) {
                leave = Math.min(leave, (outside + tol) / toward);
            }
        }
        if (met < 0 || enter > 1 || enter >= leave) return false;
        out.set(enter, sides[met], sides[met + 1], sides[met + 2]);
        return true;
    }

    @Override
    public double separation(double px, double py, double pz, double r, double tol, BoxCast.Hit out) {
        int side = foremost(px, py, pz);
        double depth = r - before(side, px, py, pz);
        if (depth <= tol) return 0;
        out.set(0, sides[side], sides[side + 1], sides[side + 2]);
        return depth;
    }

    @Override
    public void closestPoint(double px, double py, double pz, double[] out) {
        int side = foremost(px, py, pz);
        double before = before(side, px, py, pz);
        out[0] = px - sides[side] * before;
        out[1] = py - sides[side + 1] * before;
        out[2] = pz - sides[side + 2] * before;
    }

    @Override
    public int bytes() {
        return sides.length * 4;
    }

    @Override
    public void write(ByteBuffer data) {
        for (double number : sides) data.putFloat((float) number);
    }
}
