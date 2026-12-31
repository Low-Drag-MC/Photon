package com.lowdragmc.photon.client.collision;

import com.lowdragmc.photon.client.vfx.data.volume.Volume;
import java.nio.ByteBuffer;
import org.joml.Vector3f;

/** A surface known by how far from it a grid of places is. */
public final class FieldSurface implements Surface {
    /** What the distances are off by without it being told, so closer than that is touching. */
    private static final double SLACK = 1e-3;
    private static final int STEPS = 128;
    private static final int HEADER = 32;

    private final Volume volume;
    private final double step;
    private final Vector3f middle;
    private final Vector3f half;
    /** Where the first of the places is. */
    private final Vector3f first;

    /** @param volume a distance in each place, with the same step along all axes */
    public FieldSurface(Volume volume) {
        this.volume = volume;
        step = (volume.max.x - volume.min.x) / volume.width;
        middle = volume.min.add(volume.max, new Vector3f()).mul(0.5f);
        half = volume.max.sub(volume.min, new Vector3f()).mul(0.5f);
        first = new Vector3f((float) step / 2).sub(half);
    }

    @Override
    public Vector3f middle() {
        return middle;
    }

    @Override
    public Vector3f half() {
        return half;
    }

    @Override
    public double distance(double x, double y, double z) {
        double px = (x - first.x) / step, py = (y - first.y) / step, pz = (z - first.z) / step;
        double hx = Math.clamp(px, 0, volume.width - 1), hy = Math.clamp(py, 0, volume.height - 1), hz = Math.clamp(pz, 0, volume.depth - 1);
        int cx = Math.min((int) hx, volume.width - 2), cy = Math.min((int) hy, volume.height - 2), cz = Math.min((int) hz, volume.depth - 2);
        double fx = hx - cx, fy = hy - cy, fz = hz - cz;
        double low = mix(row(cx, cy, cz, fx), row(cx, cy + 1, cz, fx), fy), high = mix(row(cx, cy, cz + 1, fx), row(cx, cy + 1, cz + 1, fx), fy);
        double inside = mix(low, high, fz);
        double away = ((px - hx) * (px - hx) + (py - hy) * (py - hy) + (pz - hz) * (pz - hz)) * step * step;
        return away > 0 ? Math.sqrt(away + inside * inside) : inside;
    }

    private double row(int x, int y, int z, double part) {
        return mix(volume.get(x, y, z, 0), volume.get(x + 1, y, z, 0), part);
    }

    private static double mix(double a, double b, double part) {
        return a + (b - a) * part;
    }

    /** @return how much farther each block along the way out is: less than one between two walls */
    private double slope(double x, double y, double z, double time, BoxCast.Hit out) {
        double h = step / 2;
        double nx = distance(x + h, y, z) - distance(x - h, y, z), ny = distance(x, y + h, z) - distance(x, y - h, z), nz = distance(x, y, z + h) - distance(x, y, z - h);
        double length = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (length < 1e-12) out.set(time, 0, 1, 0);
        else out.set(time, nx / length, ny / length, nz / length);
        return Math.clamp(length / step, 0.5, 1);
    }

    @Override
    public boolean cast(double px, double py, double pz, double r, double dx, double dy, double dz, double tol, BoxCast.Hit out) {
        double whole = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double slack = Math.max(tol, SLACK);
        double away = distance(px, py, pz) - r;
        if (whole < 1e-9 || away < -step / 2) return false;
        double ex = dx / whole, ey = dy / whole, ez = dz / whole;
        // seen from there, the two sides of something thin are not mixed up
        double before = Math.max(0.75 * step - r, 0);
        double gone = 0, held = 0;
        for (int i = 0; i < STEPS; i++) {
            if (away >= -slack) held = gone;
            if (away <= slack) {
                double at = Math.max(gone - before, 0);
                slope(px + ex * at, py + ey * at, pz + ez * at, held / whole, out);
                if (out.nx * ex + out.ny * ey + out.nz * ez < -1e-6) return true;
            }
            if (gone >= whole) return false;
            double next = Math.min(Math.max(Math.abs(away), (away <= slack ? 0.25 : 0.05) * step), whole - gone);
            double then = distance(px + ex * (gone + next), py + ey * (gone + next), pz + ez * (gone + next)) - r;
            if (then < 0 && away > 0) {
                next *= away / (away - then);
                then = 0;
            }
            gone += next;
            away = then;
        }
        // so long beside it: that far, and not through what comes next
        slope(px + ex * held, py + ey * held, pz + ez * held, held / whole, out);
        double along = out.nx * ex + out.ny * ey + out.nz * ez;
        double nx = out.nx - along * ex, ny = out.ny - along * ey, nz = out.nz - along * ez;
        double length = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (length > 1e-9) out.set(held / whole, nx / length, ny / length, nz / length);
        return true;
    }

    @Override
    public double separation(double px, double py, double pz, double r, double tol, BoxCast.Hit out) {
        double depth = r - distance(px, py, pz);
        if (depth <= Math.max(tol, SLACK)) return 0;
        return depth / slope(px, py, pz, 0, out);
    }

    @Override
    public void closestPoint(double px, double py, double pz, double[] out) {
        var normal = new BoxCast.Hit();
        slope(px, py, pz, 0, normal);
        double distance = distance(px, py, pz);
        out[0] = px - normal.nx * distance;
        out[1] = py - normal.ny * distance;
        out[2] = pz - normal.nz * distance;
    }

    @Override
    public int bytes() {
        return HEADER + (volume.values.length + 1) / 2 * 4;
    }

    @Override
    public void write(ByteBuffer data) {
        data.putFloat(first.x).putFloat(first.y).putFloat(first.z).putFloat((float) step);
        data.putInt(volume.width).putInt(volume.height).putInt(volume.depth).putInt(0);
        for (float value : volume.values) data.putShort(Float.floatToFloat16(value));
        if ((volume.values.length & 1) != 0) data.putShort((short) 0);
    }
}
