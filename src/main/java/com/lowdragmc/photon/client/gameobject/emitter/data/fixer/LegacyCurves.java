package com.lowdragmc.photon.client.gameobject.emitter.data.fixer;

import com.mojang.serialization.Dynamic;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

/**
 * Rewrites bezier segments saved before LDLib2 2.2.48.1 so they evaluate as they did. The old evaluator ignored
 * the handles' x ({@code u = t}), which handles at exactly 1/3 and 2/3 reproduce. A handle at its end point's x
 * was a step whatever its y; the new one needs a distinct y for that, so an equal y is nudged one ulp toward the
 * side the old code held.
 */
public final class LegacyCurves {
    /** Written by resources that store curves outside a versioned .fx; absent means the old evaluation. */
    public static final String FORMAT_KEY = "curve_format";
    public static final int FORMAT = 2;
    /**
     * Set by the V5 fix on the data of a curve an FX instance overrides value by value: the source's segments are
     * only whole once the instance is baked, so the baker normalizes the segments the instance changed then.
     */
    public static final String PATCHED_KEY = "legacy_patched_curve";
    /** RandomCurve's choice between Unity's blend from one curve to the other and Photon's original band. */
    public static final String ENVELOPE_KEY = "envelope";

    private static final Set<String> SEGMENT_LISTS = Set.of("curves", "curves0", "curves1");

    private LegacyCurves() {
    }

    public static boolean isSegmentListKey(String key) {
        return SEGMENT_LISTS.contains(key);
    }

    /** Every Curve/RandomCurve data under {@code node}, wrapped or not; timeline channels and resources are not. */
    public static Dynamic<?> normalizeTree(Dynamic<?> node) {
        return rewriteCurveData(node, curve -> {
            var result = curve;
            for (var key : SEGMENT_LISTS) {
                var segments = curve.get(key).result();
                if (segments.isEmpty()) continue;
                var fixed = normalizeSegmentList(segments.get());
                if (fixed != segments.get()) {
                    result = result.set(key, fixed);
                }
            }
            return result;
        });
    }

    /**
     * Every RandomCurve data under {@code node} saved before a random curve could blend across (V10) keeps the band
     * between its lower and higher curve.
     */
    public static Dynamic<?> stampEnvelope(Dynamic<?> node) {
        return rewriteCurveData(node, curve -> {
            if (curve.get("curves0").asStreamOpt().result().isEmpty()
                    || curve.get("curves1").asStreamOpt().result().isEmpty()
                    || curve.get(ENVELOPE_KEY).result().isPresent()) {
                return curve;
            }
            return curve.set(ENVELOPE_KEY, curve.createBoolean(true));
        });
    }

    /** {@code node} with {@code fix} applied to each Curve/RandomCurve data map in it; untouched parts stay the same instances. */
    private static Dynamic<?> rewriteCurveData(Dynamic<?> node, UnaryOperator<Dynamic<?>> fix) {
        var mapOpt = node.getMapValues().result();
        if (mapOpt.isPresent()) {
            var result = node;
            boolean curveData = isCurveData(node);
            for (var entry : mapOpt.get().entrySet()) {
                var keyOpt = entry.getKey().asString().result();
                if (keyOpt.isEmpty()) continue;
                var key = keyOpt.get();
                if (curveData && isSegmentListKey(key)) continue;
                var child = entry.getValue();
                var fixed = rewriteCurveData(child, fix);
                if (fixed != child) {
                    result = result.set(key, fixed);
                }
            }
            return curveData ? fix.apply(result) : result;
        }
        var streamOpt = node.asStreamOpt().result();
        if (streamOpt.isPresent()) {
            var elements = streamOpt.get().toList();
            boolean hasContainer = false;
            for (var elem : elements) {
                if (elem.getMapValues().result().isPresent() || elem.asStreamOpt().result().isPresent()) {
                    hasContainer = true;
                    break;
                }
            }
            // primitive arrays hold no curves and must not be rebuilt as generic lists
            if (!hasContainer) return node;
            boolean changed = false;
            List<Dynamic<?>> mapped = new ArrayList<>(elements.size());
            for (var elem : elements) {
                var fixed = rewriteCurveData(elem, fix);
                if (fixed != elem) changed = true;
                mapped.add(fixed);
            }
            return changed ? node.createList(mapped.stream()) : node;
        }
        return node;
    }

    private static boolean isCurveData(Dynamic<?> map) {
        boolean segments = false;
        for (var key : SEGMENT_LISTS) {
            if (map.get(key).asStreamOpt().result().isPresent()) {
                segments = true;
                break;
            }
        }
        return segments && (map.get("lower").result().isPresent() || map.get("upper").result().isPresent()
                || map.get("min").result().isPresent() || map.get("max").result().isPresent());
    }

    public static Dynamic<?> normalizeSegmentList(Dynamic<?> segList) {
        var streamOpt = segList.asStreamOpt().result();
        if (streamOpt.isEmpty()) return segList;
        var segments = streamOpt.get().toList();
        boolean changed = false;
        List<Dynamic<?>> mapped = new ArrayList<>(segments.size());
        for (var seg : segments) {
            var fixed = normalizeSegment(seg);
            if (fixed != seg) changed = true;
            mapped.add(fixed);
        }
        return changed ? segList.createList(mapped.stream()) : segList;
    }

    public static Dynamic<?> normalizeSegment(Dynamic<?> seg) {
        var streamOpt = seg.asStreamOpt().result();
        if (streamOpt.isEmpty()) return seg;
        var elems = streamOpt.get().toList();
        if (elems.size() != 8) return seg;
        float[] v = new float[8];
        for (int i = 0; i < 8; i++) {
            var num = elems.get(i).asNumber().result();
            if (num.isEmpty()) return seg;
            v[i] = num.get().floatValue();
        }
        return normalize(v) ? createFloatList(seg, v) : seg;
    }

    /** In place; true when anything changed. */
    public static boolean normalize(float[] v) {
        float p0x = v[0], p0y = v[1], c0x = v[2], c0y = v[3];
        float c1x = v[4], c1y = v[5], p1x = v[6], p1y = v[7];
        float dx = p1x - p0x;
        if (!(dx > 0f)) return false;
        if (c0x == p0x) {
            // old: c0y > p0y ? p0y : p1y, so an equal y held the right value
            if (c0y == p0y && (p0y != p1y || c1y != p0y)) {
                v[3] = below(p0y);
                return true;
            }
            return false;
        }
        if (c1x == p1x) {
            // old: c1y > p1y ? p1y : p0y, so an equal y held the left value
            if (c1y == p1y && (p0y != p1y || c0y != p1y)) {
                v[5] = below(p1y);
                return true;
            }
            return false;
        }
        float newC0x = p0x + dx / 3f;
        float newC1x = p0x + dx * (2f / 3f);
        // a segment too narrow for its x to hold the thirds would turn into a step
        if (!(newC0x > p0x) || !(newC1x < p1x)) return false;
        if (Float.compare(c0x, newC0x) != 0 || Float.compare(c1x, newC1x) != 0) {
            v[2] = newC0x;
            v[4] = newC1x;
            return true;
        }
        return false;
    }

    private static float below(float y) {
        return beside(y, false);
    }

    /** {@code y} moved by the step that tells a handle's y from its end point's. */
    static float beside(float y, boolean above) {
        // the smallest step that stays a normal float, so a GPU flushing denormals still sees two values
        float step = Math.max(Math.ulp(y), Float.MIN_NORMAL);
        return above ? y + step : y - step;
    }

    /** Normalizes {@code tag} in place unless it carries {@link #FORMAT_KEY}, then stamps it. */
    public static CompoundTag upgradeResource(CompoundTag tag) {
        if (tag.getIntOr(FORMAT_KEY, 0) >= FORMAT) return tag;
        var fixed = normalizeTree(new Dynamic<>(NbtOps.INSTANCE, tag)).getValue();
        var result = fixed instanceof CompoundTag compound ? compound : tag;
        result.putInt(FORMAT_KEY, FORMAT);
        return result;
    }

    public static Tag stampResource(Tag tag) {
        if (tag instanceof CompoundTag compound) {
            compound.putInt(FORMAT_KEY, FORMAT);
        }
        return tag;
    }

    private static Dynamic<?> createFloatList(Dynamic<?> ops, float[] values) {
        return ops.createList(Stream.of(
                ops.createFloat(values[0]), ops.createFloat(values[1]),
                ops.createFloat(values[2]), ops.createFloat(values[3]),
                ops.createFloat(values[4]), ops.createFloat(values[5]),
                ops.createFloat(values[6]), ops.createFloat(values[7])));
    }
}
