package com.lowdragmc.photon.client.gameobject.emitter.data.fixer;

import com.mojang.datafixers.DataFix;
import com.mojang.datafixers.TypeRewriteRule;
import com.mojang.datafixers.schemas.Schema;
import com.mojang.serialization.Dynamic;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static com.mojang.datafixers.DSL.remainderFinder;

/**
 * V5 → V6: preserves legacy V1–V5 effect behavior after fixing three physics/math bugs in V6:
 * <ol>
 *   <li><b>ForceOverLifetime (B1):</b> V6 defaults {@code ForceOverLifetimeSetting.mode} to
 *       {@code Acceleration} (Unity/physics integration). Enabled V1–V5 {@code forceOverLifetime}
 *       blocks without an explicit {@code mode} are stamped {@code mode = "Velocity"} so old saves
 *       keep their exact per-tick velocity-addition behavior.</li>
 *   <li><b>VelocityOverLifetime.radial (B2):</b> V6 fixes the radial unit multiplier from
 *       {@code 0.01f} to {@code 0.05f} (blocks/sec → blocks/tick, 5×). Enabled V1–V5
 *       {@code velocityOverLifetime.radial} values (plus Timeline {@code velocityOverLifetime.radial}
 *       properties/clips and FXInstance overrides) are rescaled by {@code 0.2f} so radial speed
 *       matches V5.</li>
 *   <li><b>2D Parametric Bezier Curves (C2):</b> LDLib2's {@code ExplicitCubicBezierCurve2} now
 *       inverts {@code B_x(u) = x} instead of ignoring control-point X coordinates. By the Bernstein
 *       linear-X identity, setting non-step control points to {@code c0.x = p0.x + dx/3} and
 *       {@code c1.x = p0.x + 2*dx/3} makes {@code B_x(u) == p0.x + u * dx} identically, reproducing
 *       V5 curve evaluation bit-for-bit across all {@code curve}, {@code random_curve}, and Timeline
 *       keyframe channels while preserving legacy step segments.</li>
 * </ol>
 */
public final class V5ToV6BehaviorFix extends DataFix {
    public static final float RADIAL_LEGACY_SCALE = 0.2f;
    private static final float STEP_NUDGE = 1e-4f;

    public V5ToV6BehaviorFix(Schema outputSchema) {
        super(outputSchema, true);
    }

    @Override
    protected TypeRewriteRule makeRule() {
        return fixTypeEverywhereTyped("v5_to_v6_behavior_fix",
                getInputSchema().getType(PhotonReferences.FX_PROJECT),
                typed -> typed.update(remainderFinder(), this::fixStructure));
    }

    private Dynamic<?> fixStructure(Dynamic<?> dynamic) {
        return dynamic.update("fx", fx -> fx.update("fxData", this::fixFxData));
    }

    private Dynamic<?> fixFxData(Dynamic<?> fxData) {
        var result = fxData;
        if (result.get("fxObjects").result().isPresent()) {
            result = result.update("fxObjects", fxObjects ->
                    fxObjects.createList(fxObjects.asStream().map(this::fixFXObject)));
        }
        if (result.get("timeline").result().isPresent()) {
            result = result.update("timeline", this::fixTimeline);
        }
        return normalizeAllCurves(result);
    }

    private Dynamic<?> fixFXObject(Dynamic<?> fxObject) {
        return fxObject.update("data", data -> {
            var result = data;
            if (result.get("config").result().isPresent()) {
                result = result.update("config", this::fixConfig);
            }
            if (result.get("overrides").result().isPresent()) {
                result = result.update("overrides", this::fixOverrides);
            }
            return result;
        });
    }

    private Dynamic<?> fixConfig(Dynamic<?> config) {
        var result = config;
        if (result.get("forceOverLifetime").result().isPresent()) {
            result = result.update("forceOverLifetime", this::fixForceOverLifetime);
        }
        if (result.get("velocityOverLifetime").result().isPresent()) {
            result = result.update("velocityOverLifetime", this::fixVelocityOverLifetime);
        }
        if (result.get("trails").get("config").result().isPresent()) {
            result = result.update("trails", trails -> trails.update("config", this::fixConfig));
        }
        return result;
    }

    private Dynamic<?> fixForceOverLifetime(Dynamic<?> forceOverLifetime) {
        if (isEnabled(forceOverLifetime) && forceOverLifetime.get("mode").result().isEmpty()) {
            return forceOverLifetime.set("mode", forceOverLifetime.createString("Velocity"));
        }
        return forceOverLifetime;
    }

    private Dynamic<?> fixVelocityOverLifetime(Dynamic<?> velocityOverLifetime) {
        if (isEnabled(velocityOverLifetime) && velocityOverLifetime.get("radial").result().isPresent()) {
            return velocityOverLifetime.update("radial", radial -> scaleNumberFunction(radial, RADIAL_LEGACY_SCALE));
        }
        return velocityOverLifetime;
    }

    // ---- FXInstanceObject overrides --------------------------------------------------------------

    private Dynamic<?> fixOverrides(Dynamic<?> overrides) {
        var modOpt = overrides.get("modified").result();
        if (modOpt.isEmpty()) return overrides;
        var entries = modOpt.get().asStream().toList();
        if (entries.isEmpty()) return overrides;

        // Track (target + forceOverLifetime prefix) keys that already have an explicit "mode" override
        Set<String> existingForceModes = new HashSet<>();
        for (var entry : entries) {
            var path = readStringList(entry.get("path").result().orElse(null));
            if (path.size() >= 3 && "mode".equals(path.getLast()) && "forceOverLifetime".equals(path.get(path.size() - 2))) {
                var target = entry.get("target").asString("");
                existingForceModes.add(target + "|" + String.join("/", path.subList(0, path.size() - 1)));
            }
        }

        List<Dynamic<?>> updated = new ArrayList<>(entries.size());
        List<Dynamic<?>> appended = new ArrayList<>();
        for (var entry : entries) {
            if (entry.get("remove").asBoolean(false) || entry.get("value").result().isEmpty()) {
                updated.add(entry);
                continue;
            }
            var path = readStringList(entry.get("path").result().orElse(null));
            var next = entry;
            int n = path.size();
            if (n >= 2 && "forceOverLifetime".equals(path.getLast())) {
                next = entry.update("value", this::fixForceOverLifetime);
            } else if (n >= 3 && "_enable".equals(path.getLast()) && "forceOverLifetime".equals(path.get(n - 2))) {
                var val = entry.get("value").result().orElse(null);
                if (val != null && isTruthy(val)) {
                    var target = entry.get("target").asString("");
                    var prefix = path.subList(0, n - 1);
                    var key = target + "|" + String.join("/", prefix);
                    if (existingForceModes.add(key)) {
                        var modePath = new ArrayList<>(prefix);
                        modePath.add("mode");
                        var modeEntry = entry.emptyMap()
                                .set("target", entry.createString(target))
                                .set("path", entry.createList(modePath.stream().map(entry::createString)))
                                .set("value", entry.createString("Velocity"));
                        appended.add(modeEntry);
                    }
                }
            } else if (n >= 2 && "velocityOverLifetime".equals(path.getLast())) {
                next = entry.update("value", this::fixVelocityOverLifetime);
            } else if (n >= 3 && "radial".equals(path.getLast()) && "velocityOverLifetime".equals(path.get(n - 2))) {
                next = entry.update("value", val -> scaleNumberFunction(val, RADIAL_LEGACY_SCALE));
            } else if (n >= 5 && "velocityOverLifetime".equals(path.get(n - 4))
                    && "radial".equals(path.get(n - 3)) && "data".equals(path.get(n - 2))
                    && isRadialScaledLeaf(path.getLast())) {
                next = entry.update("value", val -> scaleNumber(val, RADIAL_LEGACY_SCALE));
            }
            updated.add(next);
        }
        updated.addAll(appended);
        return overrides.set("modified", overrides.createList(updated.stream()));
    }

    private static boolean isRadialScaledLeaf(String key) {
        return "number".equals(key) || "a".equals(key) || "b".equals(key)
                || "lower".equals(key) || "upper".equals(key);
    }

    // ---- Timeline migration ----------------------------------------------------------------------

    private Dynamic<?> fixTimeline(Dynamic<?> timeline) {
        if (timeline.get("tracks").result().isEmpty()) {
            return timeline;
        }
        return timeline.update("tracks", tracks ->
                tracks.createList(tracks.asStream().map(this::fixTrackEntry)));
    }

    private Dynamic<?> fixTrackEntry(Dynamic<?> entry) {
        if (entry.get("data").result().isEmpty()) {
            return entry;
        }
        return entry.update("data", data -> {
            var result = data;
            if (result.get("children").result().isPresent()) {
                result = result.update("children", children ->
                        children.createList(children.asStream().map(this::fixTrackEntry)));
            }
            if (result.get("properties").result().isPresent()) {
                result = result.update("properties", props ->
                        props.createList(props.asStream().map(this::fixAnimatedProperty)));
            }
            return result;
        });
    }

    private Dynamic<?> fixAnimatedProperty(Dynamic<?> prop) {
        var result = prop;
        boolean isRadial = "config".equals(result.get("type").asString(""))
                && "velocityOverLifetime.radial".equals(result.get("path").asString(""));
        if (isRadial) {
            if (result.get("base").result().isPresent()) {
                result = result.update("base", base ->
                        base.createList(base.asStream().map(v -> scaleNumber(v, RADIAL_LEGACY_SCALE))));
            }
            result = scaleNumericField(result, "rangeMin", RADIAL_LEGACY_SCALE);
            result = scaleNumericField(result, "rangeMax", RADIAL_LEGACY_SCALE);
            if (result.get("channels").result().isPresent()) {
                result = result.update("channels", channels ->
                        channels.createList(channels.asStream().map(ch -> scaleSegmentListY(ch, RADIAL_LEGACY_SCALE))));
            }
            if (result.get("curveClips").result().isPresent()) {
                result = result.update("curveClips", channels ->
                        channels.createList(channels.asStream().map(clipList ->
                                clipList.createList(clipList.asStream().map(clip ->
                                        clip.get("curve").result().isPresent()
                                                ? clip.update("curve", c -> scaleNumberFunction(c, RADIAL_LEGACY_SCALE))
                                                : clip)))));
            }
            if (result.get("exprClips").result().isPresent()) {
                result = result.update("exprClips", channels ->
                        channels.createList(channels.asStream().map(clipList ->
                                clipList.createList(clipList.asStream().map(clip -> {
                                    var exprOpt = clip.get("expr").asString().result();
                                    if (exprOpt.isPresent() && !exprOpt.get().isBlank()) {
                                        return clip.set("expr", clip.createString("(" + exprOpt.get() + ") * 0.2"));
                                    }
                                    return clip;
                                })))));
            }
            if (result.get("exprs").result().isPresent()) {
                result = result.update("exprs", exprs ->
                        exprs.createList(exprs.asStream().map(expr -> {
                            var strOpt = expr.asString().result();
                            if (strOpt.isPresent() && !strOpt.get().isBlank()) {
                                return expr.createString("(" + strOpt.get() + ") * 0.2");
                            }
                            return expr;
                        })));
            }
        }
        // C2: normalize all Timeline keyframe channel bezier segments (after radial Y scaling)
        if (result.get("channels").result().isPresent()) {
            result = result.update("channels", channels ->
                    channels.createList(channels.asStream().map(V5ToV6BehaviorFix::normalizeSegmentList)));
        }
        return result;
    }

    // ---- NumberFunction scaling (B2) -------------------------------------------------------------

    private static Dynamic<?> scaleNumberFunction(Dynamic<?> nf, float factor) {
        var type = nf.get("type").asString("");
        return switch (type) {
            case "constant" -> nf.update("data", data -> scaleNumericField(data, "number", factor));
            case "random_constant" -> nf.update("data", data -> {
                var res = scaleNumericField(data, "a", factor);
                return scaleNumericField(res, "b", factor);
            });
            case "curve", "random_curve" -> nf.update("data", data -> {
                var res = scaleNumericField(data, "lower", factor);
                res = scaleNumericField(res, "upper", factor);
                var newLowerOpt = res.get("lower").asNumber().result();
                if (newLowerOpt.isPresent()) {
                    float newLower = newLowerOpt.get().floatValue();
                    var minOpt = res.get("min").asNumber().result();
                    if (minOpt.isPresent() && minOpt.get().floatValue() > newLower) {
                        res = res.set("min", res.createFloat(newLower));
                    }
                }
                var newUpperOpt = res.get("upper").asNumber().result();
                if (newUpperOpt.isPresent()) {
                    float newUpper = newUpperOpt.get().floatValue();
                    var maxOpt = res.get("max").asNumber().result();
                    if (maxOpt.isPresent() && maxOpt.get().floatValue() < newUpper) {
                        res = res.set("max", res.createFloat(newUpper));
                    }
                }
                return res;
            });
            default -> nf;
        };
    }

    private static Dynamic<?> scaleNumericField(Dynamic<?> map, String key, float factor) {
        var opt = map.get(key).result();
        if (opt.isEmpty()) return map;
        var scaled = scaleNumber(opt.get(), factor);
        return scaled == opt.get() ? map : map.set(key, scaled);
    }

    private static Dynamic<?> scaleNumber(Dynamic<?> value, float factor) {
        var numOpt = value.asNumber().result();
        if (numOpt.isEmpty()) return value;
        Number n = numOpt.get();
        if (n instanceof Double) {
            return value.createDouble(n.doubleValue() * factor);
        }
        return value.createFloat(n.floatValue() * factor);
    }

    // ---- Recursive Curve / RandomCurve Bezier normalization (C2) ---------------------------------

    private static Dynamic<?> normalizeAllCurves(Dynamic<?> node) {
        var mapOpt = node.getMapValues().result();
        if (mapOpt.isPresent()) {
            var type = node.get("type").asString("");
            if ("curve".equals(type)) {
                var dataOpt = node.get("data").result();
                if (dataOpt.isPresent()) {
                    var curvesOpt = dataOpt.get().get("curves").result();
                    if (curvesOpt.isPresent()) {
                        var curves = curvesOpt.get();
                        var fixed = normalizeSegmentList(curves);
                        return fixed == curves ? node : node.set("data", dataOpt.get().set("curves", fixed));
                    }
                }
            }
            if ("random_curve".equals(type)) {
                var dataOpt = node.get("data").result();
                if (dataOpt.isPresent()) {
                    var data = dataOpt.get();
                    var updated = data;
                    var c0Opt = updated.get("curves0").result();
                    if (c0Opt.isPresent()) {
                        var fixed0 = normalizeSegmentList(c0Opt.get());
                        if (fixed0 != c0Opt.get()) updated = updated.set("curves0", fixed0);
                    }
                    var c1Opt = updated.get("curves1").result();
                    if (c1Opt.isPresent()) {
                        var fixed1 = normalizeSegmentList(c1Opt.get());
                        if (fixed1 != c1Opt.get()) updated = updated.set("curves1", fixed1);
                    }
                    return updated == data ? node : node.set("data", updated);
                }
            }
            var result = node;
            for (var entry : mapOpt.get().entrySet()) {
                var keyOpt = entry.getKey().asString().result();
                if (keyOpt.isEmpty()) continue;
                var child = entry.getValue();
                var fixed = normalizeAllCurves(child);
                if (fixed != child) {
                    result = result.set(keyOpt.get(), fixed);
                }
            }
            return result;
        }

        // Only recurse into lists whose elements are compound/list containers; primitive arrays
        // (IntArrayTag, ByteArrayTag, LongArrayTag, Float list, String list) cannot contain curve wrappers
        // and must not be rewritten into generic ListTags.
        var streamOpt = node.asStreamOpt().result();
        if (streamOpt.isPresent()) {
            var elements = streamOpt.get().toList();
            if (elements.isEmpty()) return node;
            boolean hasContainer = false;
            for (var elem : elements) {
                if (elem.getMapValues().result().isPresent() || elem.asStreamOpt().result().isPresent()) {
                    hasContainer = true;
                    break;
                }
            }
            if (!hasContainer) return node;
            boolean changed = false;
            List<Dynamic<?>> mapped = new ArrayList<>(elements.size());
            for (var elem : elements) {
                var fixed = normalizeAllCurves(elem);
                if (fixed != elem) changed = true;
                mapped.add(fixed);
            }
            return changed ? node.createList(mapped.stream()) : node;
        }
        return node;
    }

    private static Dynamic<?> scaleSegmentListY(Dynamic<?> segList, float factor) {
        var streamOpt = segList.asStreamOpt().result();
        if (streamOpt.isEmpty()) return segList;
        var segments = streamOpt.get().toList();
        boolean changed = false;
        List<Dynamic<?>> mapped = new ArrayList<>(segments.size());
        for (var seg : segments) {
            var fixed = scaleSegmentY(seg, factor);
            if (fixed != seg) changed = true;
            mapped.add(fixed);
        }
        return changed ? segList.createList(mapped.stream()) : segList;
    }

    private static Dynamic<?> scaleSegmentY(Dynamic<?> seg, float factor) {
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
        v[1] *= factor;
        v[3] *= factor;
        v[5] *= factor;
        v[7] *= factor;
        return createFloatList(seg, v);
    }

    private static Dynamic<?> normalizeSegmentList(Dynamic<?> segList) {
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

    private static Dynamic<?> normalizeSegment(Dynamic<?> seg) {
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
        float p0x = v[0], p0y = v[1], c0x = v[2], c0y = v[3];
        float c1x = v[4], c1y = v[5], p1x = v[6], p1y = v[7];
        float dx = p1x - p0x;
        if (dx <= 0f) {
            return seg;
        }
        boolean changed = false;
        if (c0x == p0x) {
            // Old ExplicitCubicBezierCurve2 returned (c0y > p0y ? p0y : p1y).
            // New ExplicitCubicBezierCurve2 treats c0 == p0 as smooth zero-weight; nudge c0y below p0y
            // so stepHold() stays StepHold.RIGHT (= p1y).
            if (c0y == p0y && (p0y != p1y || c1y != p0y)) {
                v[3] = p0y - STEP_NUDGE;
                changed = true;
            }
        } else if (c1x == p1x) {
            // Old ExplicitCubicBezierCurve2 returned (c1y > p1y ? p1y : p0y).
            // Nudge c1y below p1y so stepHold() stays StepHold.LEFT (= p0y).
            if (c1y == p1y && (p0y != p1y || c0y != p1y)) {
                v[5] = p1y - STEP_NUDGE;
                changed = true;
            }
        } else {
            float newC0x = p0x + dx / 3f;
            float newC1x = p0x + dx * (2f / 3f);
            if (Float.compare(c0x, newC0x) != 0 || Float.compare(c1x, newC1x) != 0) {
                v[2] = newC0x;
                v[4] = newC1x;
                changed = true;
            }
        }
        return changed ? createFloatList(seg, v) : seg;
    }

    private static Dynamic<?> createFloatList(Dynamic<?> ops, float[] values) {
        return ops.createList(Stream.of(
                ops.createFloat(values[0]), ops.createFloat(values[1]),
                ops.createFloat(values[2]), ops.createFloat(values[3]),
                ops.createFloat(values[4]), ops.createFloat(values[5]),
                ops.createFloat(values[6]), ops.createFloat(values[7])));
    }

    // ---- Helpers ---------------------------------------------------------------------------------

    private static boolean isEnabled(Dynamic<?> group) {
        var opt = group.get("_enable").result();
        return opt.isPresent() && isTruthy(opt.get());
    }

    private static boolean isTruthy(Dynamic<?> val) {
        var bool = val.asBoolean().result();
        if (bool.isPresent()) return bool.get();
        return val.asNumber().result().map(n -> n.intValue() != 0).orElse(false);
    }

    private static List<String> readStringList(Dynamic<?> list) {
        if (list == null) return List.of();
        return list.asStream().map(d -> d.asString("")).toList();
    }
}
