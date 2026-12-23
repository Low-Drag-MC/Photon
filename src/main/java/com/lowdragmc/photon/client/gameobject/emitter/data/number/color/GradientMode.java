package com.lowdragmc.photon.client.gameobject.emitter.data.number.color;

import com.lowdragmc.lowdraglib2.math.GradientColor;
import org.joml.Vector2f;
import org.joml.Vector4f;
import org.joml.Vector4fc;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * How a {@link GradientColor} is evaluated between its keys, after Unity 2022.3's {@code GradientMode}.
 * Stops are gamma-space floats (premultiplied by the intensity for HDR gradients); colour and alpha keys
 * are evaluated independently.
 */
public enum GradientMode {
    /** Linear interpolation of the stored values: exactly {@link GradientColor#getRGB} / {@link GradientColor#getAlpha}. */
    Blend,
    /** Stepped: every {@code t} takes the first key at or after it, the last key past the end. */
    Fixed,
    /** Colour interpolated in Oklab (alpha stays linear), converted from and back to gamma space. */
    PerceptualBlend;

    public static final List<GradientMode> VALUES = List.of(values());

    /** Where a gradient editor reads the edited gradient's mode, and the setter it calls on a pick. */
    public record Binding(Supplier<GradientMode> getter, Consumer<GradientMode> setter) {
        public GradientMode get() {
            return orBlend(getter.get());
        }

        /** This binding, running {@code after} once a pick has been set. */
        public Binding then(Runnable after) {
            return new Binding(getter, mode -> {
                setter.accept(mode);
                after.run();
            });
        }
    }

    public String langKey() {
        return "photon.gradient.mode." + name().toLowerCase();
    }

    public static GradientMode orBlend(@Nullable GradientMode mode) {
        return mode == null ? Blend : mode;
    }

    /** Parses a saved {@link #name()}; anything unknown is {@link #Blend}. */
    public static GradientMode byName(@Nullable String name) {
        if (name != null) {
            for (var mode : values()) {
                if (mode.name().equals(name)) return mode;
            }
        }
        return Blend;
    }

    /**
     * Samples {@code gradient} at {@code t} into {@code out} as unclamped rgba. A component that comes out NaN (two
     * keys at the same time, which {@link GradientColor#getRGB} divides by) is 0, as {@link #getColor} packs it.
     */
    public Vector4f sample(GradientColor gradient, float t, Vector4f out) {
        switch (this) {
            case Blend -> {
                var rgb = gradient.getRGB(t);
                out.set(rgb.x, rgb.y, rgb.z, gradient.getAlpha(t));
            }
            case Fixed -> {
                var rgb = gradient.getRgbP();
                var alpha = gradient.getAP();
                if (rgb.isEmpty()) {
                    out.set(1, 1, 1);
                } else {
                    var key = rgb.get(fixedIndex(rgb.size(), i -> rgb.get(i).x(), t));
                    out.set(key.y(), key.z(), key.w());
                }
                out.w = alpha.isEmpty() ? 1 : alpha.get(fixedIndex(alpha.size(), i -> alpha.get(i).x(), t)).y();
            }
            case PerceptualBlend -> {
                samplePerceptual(gradient.getRgbP(), t, out);
                out.w = gradient.getAP().isEmpty() ? 1 : gradient.getAlpha(t);
            }
        }
        // an HDR sample is a float colour on the GPU, where a NaN spreads through bloom
        if (Float.isNaN(out.x)) out.x = 0;
        if (Float.isNaN(out.y)) out.y = 0;
        if (Float.isNaN(out.z)) out.z = 0;
        if (Float.isNaN(out.w)) out.w = 0;
        return out;
    }

    /**
     * As {@link #sample}, packed to 8-bit ARGB the way {@link GradientColor#getColor} packs, with {@link ColorBytes}.
     * For {@link #Blend} the floats are {@code getColor}'s own, so an LDR gradient that predates the modes samples as it
     * did, except that a stretch between keys of the same colour no longer drops a step where float noise lands under it.
     */
    public int getColor(GradientColor gradient, float t) {
        if (this == Blend) return blendColor(gradient, t);
        var color = sample(gradient, t, new Vector4f());
        return ColorBytes.argb(clamp01(color.w), clamp01(color.x), clamp01(color.y), clamp01(color.z));
    }

    /** {@link GradientColor#getColor}'s floats, packed with {@link ColorBytes}; no scratch vector, it runs per particle. */
    private static int blendColor(GradientColor gradient, float t) {
        float alpha = gradient.getAlpha(t);
        var keys = gradient.getRgbP();
        var first = keys.getFirst();
        if (t < first.x()) return ColorBytes.argb(alpha, first.y(), first.z(), first.w());
        for (int i = 0; i < keys.size() - 1; i++) {
            var s = keys.get(i);
            var e = keys.get(i + 1);
            if (t >= s.x() && t <= e.x()) {
                return ColorBytes.argb(alpha, blendLerp(s.x(), s.y(), e.x(), e.y(), t), blendLerp(s.x(), s.z(), e.x(), e.z(), t),
                        blendLerp(s.x(), s.w(), e.x(), e.w(), t));
            }
        }
        var last = keys.getLast();
        return ColorBytes.argb(alpha, last.y(), last.z(), last.w());
    }

    private static float blendLerp(float startT, float start, float endT, float end, float t) {
        return start * (endT - t) / (endT - startT) + end * (t - startT) / (endT - startT);
    }

    private interface KeyTime {
        float at(int index);
    }

    private static int fixedIndex(int size, KeyTime time, float t) {
        int i = 0;
        while (i < size - 1 && t > time.at(i)) i++;
        return i;
    }

    private static void samplePerceptual(List<? extends Vector4fc> keys, float t, Vector4f out) {
        if (keys.isEmpty()) {
            out.set(1, 1, 1);
            return;
        }
        var first = keys.getFirst();
        if (!(t > first.x())) {
            out.set(first.y(), first.z(), first.w());
            return;
        }
        for (int i = 0; i < keys.size() - 1; i++) {
            var s = keys.get(i);
            var e = keys.get(i + 1);
            if (t >= s.x() && t <= e.x()) {
                float f = e.x() > s.x() ? (t - s.x()) / (e.x() - s.x()) : 1f;
                // on a key: its stored value, not an Oklab round trip of it
                if (f >= 1f) {
                    out.set(e.y(), e.z(), e.w());
                } else if (f <= 0f) {
                    out.set(s.y(), s.z(), s.w());
                } else {
                    oklabMix(s, e, f, out);
                }
                return;
            }
        }
        var last = keys.getLast();
        out.set(last.y(), last.z(), last.w());
    }

    /** Mixes two gamma-space rgb keys ({@code y z w}) in Oklab into {@code out.xyz}, gamma-space again. */
    static void oklabMix(Vector4fc from, Vector4fc to, float f, Vector4f out) {
        double[] a = toOklab(toLinear(from.y()), toLinear(from.z()), toLinear(from.w()));
        double[] b = toOklab(toLinear(to.y()), toLinear(to.z()), toLinear(to.w()));
        double L = a[0] + (b[0] - a[0]) * f;
        double A = a[1] + (b[1] - a[1]) * f;
        double B = a[2] + (b[2] - a[2]) * f;
        double l = cube(L + 0.3963377774 * A + 0.2158037573 * B);
        double m = cube(L - 0.1055613458 * A - 0.0638541728 * B);
        double s = cube(L - 0.0894841775 * A - 1.2914855480 * B);
        out.x = (float) toGamma(4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s);
        out.y = (float) toGamma(-1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s);
        out.z = (float) toGamma(-0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s);
    }

    // Math.cbrt is signed, so a negative LMS component (toLinear never yields one) still has a root
    private static double[] toOklab(double r, double g, double b) {
        double l = Math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b);
        double m = Math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b);
        double s = Math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b);
        return new double[]{
                0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
                1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
                0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s};
    }

    /** Unity's gamma-to-linear: the sRGB curve up to 1, {@code v^2.2} above it (HDR), negatives as 0. */
    static double toLinear(double v) {
        if (!(v > 0.04045)) return Math.max(0, v) / 12.92;
        if (v < 1) return Math.pow((v + 0.055) / 1.055, 2.4);
        return Math.pow(v, 2.2);
    }

    /** The inverse of {@link #toLinear}; out-of-gamut negatives come back as 0, as in Unity. */
    static double toGamma(double v) {
        if (!(v > 0)) return 0;
        if (v <= 0.0031308) return v * 12.92;
        if (v <= 1) return 1.055 * Math.pow(v, 1 / 2.4) - 0.055;
        return Math.pow(v, 1 / 2.2);
    }

    private static double cube(double v) {
        return v * v * v;
    }

    private static float clamp01(float v) {
        return v > 0 ? Math.min(v, 1f) : 0f;
    }

    /** Copies the stops of {@code from} into {@code into}, keeping {@code into}'s identity. */
    public static void copyStops(GradientColor from, GradientColor into) {
        if (from == into) return;
        into.getRgbP().clear();
        from.getRgbP().forEach(stop -> into.getRgbP().add(new Vector4f(stop)));
        into.getAP().clear();
        from.getAP().forEach(stop -> into.getAP().add(new Vector2f(stop)));
    }
}
