package com.lowdragmc.photon.client.gameobject.emitter.data.fixer;

import com.mojang.datafixers.DataFix;
import com.mojang.datafixers.TypeRewriteRule;
import com.mojang.datafixers.schemas.Schema;
import com.mojang.serialization.Dynamic;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import static com.mojang.datafixers.DSL.remainderFinder;

/**
 * V5 → V6: keeps V1–V5 saves behaving as before:
 * <ul>
 *   <li>{@code forceOverLifetime} without a mode, enabled or timeline-animated, gets {@code mode = Velocity}
 *       (V6 defaults to Acceleration);</li>
 *   <li>enabled {@code velocityOverLifetime.radial} values, timeline tracks and instance overrides are scaled
 *       by 0.2 (its unit multiplier went from 0.01 to 0.05);</li>
 *   <li>bezier segments everywhere are rewritten by {@link LegacyCurves}.</li>
 * </ul>
 */
public final class V5ToV6BehaviorFix extends DataFix {
    public static final float RADIAL_LEGACY_SCALE = 0.2f;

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
        Set<UUID> forceAnimated = new HashSet<>();
        result.get("timeline").get("tracks").result().ifPresent(tracks ->
                tracks.asStream().forEach(track -> collectForceTargets(track, forceAnimated)));
        if (result.get("fxObjects").result().isPresent()) {
            result = result.update("fxObjects", fxObjects ->
                    fxObjects.createList(fxObjects.asStream().map(obj -> fixFXObject(obj, forceAnimated))));
        }
        if (result.get("timeline").result().isPresent()) {
            result = result.update("timeline", this::fixTimeline);
        }
        var placed = new PlacedStamps();
        forceAnimated.forEach(id -> placed.add(id, List.of("config", "forceOverLifetime", "mode"), d -> d.createString("Velocity")));
        return LegacyCurves.normalizeTree(placed.apply(result));
    }

    private static void collectForceTargets(Dynamic<?> track, Set<UUID> out) {
        var data = track.get("data");
        data.get("children").result().ifPresent(children ->
                children.asStream().forEach(child -> collectForceTargets(child, out)));
        var target = V6ToV7Phase1Fix.readUuid(data.get("target").result().orElse(null));
        if (target == null) return;
        data.get("properties").result().ifPresent(props -> props.asStream().forEach(prop -> {
            if ("config".equals(prop.get("type").asString(""))
                    && prop.get("path").asString("").startsWith("forceOverLifetime.")) {
                out.add(target);
            }
        }));
    }

    private Dynamic<?> fixFXObject(Dynamic<?> fxObject, Set<UUID> forceAnimated) {
        return fxObject.update("data", data -> {
            var result = data;
            if (result.get("config").result().isPresent()) {
                var id = V6ToV7Phase1Fix.readUuid(result.get("transform").get("id").result().orElse(null));
                boolean animated = id != null && forceAnimated.contains(id);
                result = result.update("config", config -> fixConfig(config, animated));
            }
            if (result.get("overrides").result().isPresent()) {
                result = result.update("overrides", this::fixOverrides);
            }
            return result;
        });
    }

    private Dynamic<?> fixConfig(Dynamic<?> config, boolean forceAnimated) {
        var result = config;
        if (result.get("forceOverLifetime").result().isPresent()) {
            result = result.update("forceOverLifetime", force -> fixForceOverLifetime(force, forceAnimated));
        }
        if (result.get("velocityOverLifetime").result().isPresent()) {
            result = result.update("velocityOverLifetime", this::fixVelocityOverLifetime);
        }
        if (result.get("trails").get("config").result().isPresent()) {
            result = result.update("trails", trails -> trails.update("config", nested -> fixConfig(nested, false)));
        }
        return result;
    }

    private Dynamic<?> fixForceOverLifetime(Dynamic<?> forceOverLifetime, boolean animated) {
        if ((animated || isEnabled(forceOverLifetime)) && forceOverLifetime.get("mode").result().isEmpty()) {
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
        Set<String> patchedCurves = new HashSet<>();
        for (var entry : entries) {
            if (entry.get("remove").asBoolean(false) || entry.get("value").result().isEmpty()) {
                updated.add(entry);
                continue;
            }
            var path = readStringList(entry.get("path").result().orElse(null));
            var next = entry;
            int n = path.size();
            if (n >= 4 && isIndex(path.getLast()) && isIndex(path.get(n - 2)) && LegacyCurves.isSegmentListKey(path.get(n - 3))) {
                // a single value of a segment: the rest of it is in the source, so the baker normalizes it
                var target = entry.get("target").asString("");
                var mark = new ArrayList<>(path.subList(0, n - 3));
                mark.add(LegacyCurves.PATCHED_KEY);
                if (patchedCurves.add(target + "|" + String.join("/", mark))) {
                    appended.add(entry.emptyMap()
                            .set("target", entry.createString(target))
                            .set("path", entry.createList(mark.stream().map(entry::createString)))
                            .set("value", entry.createBoolean(true)));
                }
            } else if (n >= 2 && "forceOverLifetime".equals(path.getLast())) {
                next = entry.update("value", force -> fixForceOverLifetime(force, false));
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
            } else if (n >= 2 && LegacyCurves.isSegmentListKey(path.getLast())) {
                next = entry.update("value", LegacyCurves::normalizeSegmentList);
            } else if (n >= 3 && LegacyCurves.isSegmentListKey(path.get(n - 2)) && isIndex(path.getLast())) {
                next = entry.update("value", LegacyCurves::normalizeSegment);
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

    private static boolean isIndex(String segment) {
        return !segment.isEmpty() && segment.chars().allMatch(Character::isDigit);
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
        // after the radial scaling: scaled afterwards, a step's one-ulp nudge can round away
        if (result.get("channels").result().isPresent()) {
            result = result.update("channels", channels ->
                    channels.createList(channels.asStream().map(LegacyCurves::normalizeSegmentList)));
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
