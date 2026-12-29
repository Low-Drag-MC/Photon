package com.lowdragmc.photon.client.vfx.shape;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import lombok.Getter;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2f;
import org.joml.Vector3f;
import oshi.util.tuples.Pair;

/** The lines an editor draws where a shape is, in the shape's own frame. */
public final class ShapeLines {
    private static final int ROUND = 48;
    /** Nobody counts lines closer than that, and a number typed wrongly must not be a million of them. */
    private static final int MOST = 64;

    private final Function<String, Object> values;
    @Getter
    private final List<Pair<Vector3f, Vector3f>> lines = new ArrayList<>();

    /** @param values what someone chose for a port of the shape */
    public ShapeLines(Function<String, Object> values) {
        this.values = values;
    }

    public float number(String port) {
        return values.apply(port) instanceof Number number ? number.floatValue() : 0;
    }

    public int count(String port) {
        return Mth.clamp((int) number(port), 1, MOST);
    }

    public Vector3f vector(String port) {
        return spread(values.apply(port), new Vector3f());
    }

    /** Of three numbers, or of two for a flat thing. */
    static Vector3f spread(@Nullable Object value, Vector3f otherwise) {
        if (value instanceof Vector3f vector) return new Vector3f(vector);
        if (value instanceof Vector2f flat) return new Vector3f(flat.x, 0, flat.y);
        return value instanceof Number number ? new Vector3f(number.floatValue()) : otherwise;
    }

    public ShapeLines line(Vector3f from, Vector3f to) {
        lines.add(new Pair<>(from, to));
        return this;
    }

    /** @param point where it is for a share of the way */
    public ShapeLines curve(int pieces, Function<Float, Vector3f> point) {
        for (int i = 0; i < pieces; i++) line(point.apply((float) i / pieces), point.apply((i + 1f) / pieces));
        return this;
    }

    /** Lying flat at a height. */
    public ShapeLines ring(float radius, float height, float arc) {
        if (radius == 0) return this;
        return curve(Math.max(2, Mth.ceil(ROUND * Math.min(Math.abs(arc), 360) / 360)), share -> around(radius, height, share * arc));
    }

    /** One standing upright, a half from the bottom to the top. */
    public ShapeLines meridian(float radius, float degrees) {
        return curve(ROUND / 2, share -> around(radius * Mth.sin(share * Mth.PI), -radius * Mth.cos(share * Mth.PI), degrees));
    }

    public ShapeLines ball(float radius, float arc) {
        ring(radius, 0, arc);
        quarters(arc, degrees -> meridian(radius, degrees));
        return this;
    }

    public ShapeLines box(Vector3f size) {
        var half = new Vector3f(size).mul(0.5f);
        for (int i = 0; i < 4; i++) {
            float a = (i & 1) == 0 ? -1 : 1, b = (i & 2) == 0 ? -1 : 1;
            line(new Vector3f(-1, a, b).mul(half), new Vector3f(1, a, b).mul(half));
            line(new Vector3f(a, -1, b).mul(half), new Vector3f(a, 1, b).mul(half));
            line(new Vector3f(a, b, -1).mul(half), new Vector3f(a, b, 1).mul(half));
        }
        return this;
    }

    public ShapeLines rectangle(Vector3f size) {
        var half = new Vector3f(size).mul(0.5f);
        for (int side : new int[]{-1, 1}) {
            line(new Vector3f(-half.x, 0, side * half.z), new Vector3f(half.x, 0, side * half.z));
            line(new Vector3f(side * half.x, 0, -half.z), new Vector3f(side * half.x, 0, half.z));
        }
        return this;
    }

    /** Each quarter of a circle there is, and where it ends. */
    void quarters(float arc, Consumer<Float> at) {
        for (float degrees = 0; degrees < Math.min(Math.abs(arc), 360); degrees += 90) at.accept(Math.copySign(degrees, arc));
        if (Math.abs(arc) < 360) at.accept(arc);
    }

    static Vector3f around(float radius, float height, float degrees) {
        float turn = degrees * Mth.DEG_TO_RAD;
        return new Vector3f(radius * Mth.cos(turn), height, radius * Mth.sin(turn));
    }
}
