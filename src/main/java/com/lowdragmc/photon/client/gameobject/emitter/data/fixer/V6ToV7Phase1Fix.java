package com.lowdragmc.photon.client.gameobject.emitter.data.fixer;

import com.mojang.datafixers.DataFix;
import com.mojang.datafixers.TypeRewriteRule;
import com.mojang.datafixers.schemas.Schema;
import com.mojang.serialization.Dynamic;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import static com.mojang.datafixers.DSL.remainderFinder;

/**
 * V6 → V7: keeps V1–V6 saves behaving as before. Each stamp also applies to timeline-animated values and
 * instance overrides, and is skipped where the mode is already explicit:
 * <ul>
 *   <li>non-zero {@code emission.distanceRate}: {@code distanceMode = Spacing} (V7 defaults to Density);</li>
 *   <li>non-zero {@code startDelay}: {@code delayMode = Particle} (V7 defaults to Emitter);</li>
 *   <li>enabled rotation over lifetime / by speed: {@code mode = AbsoluteAngle} (V7 defaults to AngularVelocity);</li>
 *   <li>enabled physics: {@code physics.gravity} moves to {@code gravityModifier} scaled by 16 / 9.81 and
 *       {@code gravityMode = Legacy} keeps it per-lifetime and tied to the physics module; with physics off the
 *       gravity is dropped, since it never applied.</li>
 *   <li>every particle emitter's {@code noise}, even switched off: {@code legacy = true} with the old position,
 *       quality, frequency and remap curve defaults, since a track or an override may switch it on (V7 noise is a
 *       field).</li>
 * </ul>
 */
public final class V6ToV7Phase1Fix extends DataFix {

    /** Exact conversion factor from legacy Photon gravity (0.04 blocks/tick² = 16 m/s²) to Unity (9.81 m/s²). */
    public static final float LEGACY_GRAVITY_TO_UNITY = 16.0f / 9.81f;

    public V6ToV7Phase1Fix(Schema outputSchema) {
        super(outputSchema, true);
    }

    @Override
    protected TypeRewriteRule makeRule() {
        return fixTypeEverywhereTyped("v6_to_v7_phase1_fix",
                getInputSchema().getType(PhotonReferences.FX_PROJECT),
                typed -> typed.update(remainderFinder(), this::fixStructure));
    }

    private Dynamic<?> fixStructure(Dynamic<?> dynamic) {
        return dynamic.update("fx", fx -> fx.update("fxData", this::fixFxData));
    }

    private static final class AnimatedFlags {
        final Set<UUID> distanceRate = new HashSet<>();
        final Set<UUID> startDelay = new HashSet<>();
        final Set<UUID> rotationOverLifetime = new HashSet<>();
        final Set<UUID> rotationBySpeed = new HashSet<>();
        final Set<UUID> physicsEnable = new HashSet<>();
        final Set<UUID> physicsGravity = new HashSet<>();
    }

    private Dynamic<?> fixFxData(Dynamic<?> fxData) {
        var animated = new AnimatedFlags();
        fxData.get("timeline").result().ifPresent(timeline -> collectAnimatedTargets(timeline, animated));

        Set<UUID> physicsEnabledTargets = new HashSet<>();
        Set<UUID> knownTargets = new HashSet<>();
        fxData.get("fxObjects").result().ifPresent(fxObjects ->
                fxObjects.asStream().forEach(obj -> {
                    var dataOpt = obj.get("data").result();
                    if (dataOpt.isEmpty()) return;
                    var data = dataOpt.get();
                    var id = readUuid(data.get("transform").get("id").result().orElse(null));
                    if (id == null) return;
                    knownTargets.add(id);
                    var physOpt = data.get("config").get("physics").result();
                    if (physOpt.isPresent() && physOpt.get().get("_enable").asBoolean(false)) {
                        physicsEnabledTargets.add(id);
                    }
                }));

        var result = fxData;
        if (result.get("fxObjects").result().isPresent()) {
            result = result.update("fxObjects", fxObjects ->
                    fxObjects.createList(fxObjects.asStream().map(obj -> fixFXObject(obj, animated))));
        }
        if (result.get("timeline").result().isPresent()) {
            result = result.update("timeline", timeline ->
                    fixTimeline(timeline, knownTargets, physicsEnabledTargets, animated.physicsEnable));
        }
        var placed = new PlacedStamps();
        animated.distanceRate.forEach(id -> placed.add(id, List.of("config", "emission", "distanceMode"), d -> d.createString("Spacing")));
        animated.startDelay.forEach(id -> placed.add(id, List.of("config", "delayMode"), d -> d.createString("Particle")));
        animated.rotationOverLifetime.forEach(id -> placed.add(id, List.of("config", "rotationOverLifetime", "mode"), d -> d.createString("AbsoluteAngle")));
        animated.rotationBySpeed.forEach(id -> placed.add(id, List.of("config", "rotationBySpeed", "mode"), d -> d.createString("AbsoluteAngle")));
        animated.physicsEnable.forEach(id -> placed.add(id, List.of("config", "gravityMode"), d -> d.createString("Legacy")));
        animated.physicsGravity.forEach(id -> placed.add(id, List.of("config", "gravityMode"), d -> d.createString("Legacy")));
        return placed.apply(result);
    }

    private Dynamic<?> fixFXObject(Dynamic<?> fxObject, AnimatedFlags animated) {
        boolean particle = "particle_emitter".equals(fxObject.get("type").asString(""));
        return fxObject.update("data", data -> {
            var result = data;
            var objectId = readUuid(result.get("transform").get("id").result().orElse(null));
            if (result.get("config").result().isPresent()) {
                result = result.update("config", cfg -> fixConfig(cfg, objectId, animated));
                if (particle) {
                    result = result.update("config", V6ToV7Phase1Fix::stampNoise);
                }
            }
            if (result.get("overrides").result().isPresent()) {
                result = result.update("overrides", this::fixOverrides);
            }
            return result;
        });
    }

    private Dynamic<?> fixConfig(Dynamic<?> config, @Nullable UUID objectId, AnimatedFlags animated) {
        var result = config;
        boolean animDist = objectId != null && animated.distanceRate.contains(objectId);
        boolean animDelay = objectId != null && animated.startDelay.contains(objectId);
        boolean animRol = objectId != null && animated.rotationOverLifetime.contains(objectId);
        boolean animRbs = objectId != null && animated.rotationBySpeed.contains(objectId);
        boolean animPhysEnable = objectId != null && animated.physicsEnable.contains(objectId);

        if (result.get("emission").result().isPresent()) {
            result = result.update("emission", emission -> fixEmission(emission, animDist));
        }
        if (result.get("delayMode").result().isEmpty()) {
            var startDelayOpt = result.get("startDelay").result();
            if (animDelay || (startDelayOpt.isPresent() && hasNonZeroNumberFunction(startDelayOpt.get()))) {
                result = result.set("delayMode", result.createString("Particle"));
            }
        }
        if (result.get("rotationOverLifetime").result().isPresent()) {
            result = result.update("rotationOverLifetime", rol -> fixRotationModule(rol, animRol));
        }
        if (result.get("rotationBySpeed").result().isPresent()) {
            result = result.update("rotationBySpeed", rbs -> fixRotationModule(rbs, animRbs));
        }
        var physOpt = result.get("physics").result();
        boolean physEnabled = animPhysEnable || physOpt.map(p -> p.get("_enable").asBoolean(false)).orElse(false);
        if (physOpt.isPresent()) {
            var phys = physOpt.get();
            var gravOpt = phys.get("gravity").result();
            if (gravOpt.isPresent()) {
                if (physEnabled && result.get("gravityModifier").result().isEmpty()
                        && hasNonZeroNumberFunction(gravOpt.get())) {
                    result = result.set("gravityModifier", scaleNumberFunction(gravOpt.get(), LEGACY_GRAVITY_TO_UNITY));
                }
                result = result.set("physics", phys.remove("gravity"));
            }
        }
        if (physEnabled && result.get("gravityMode").result().isEmpty()) {
            result = result.set("gravityMode", result.createString("Legacy"));
        }
        return result;
    }

    private Dynamic<?> fixEmission(Dynamic<?> emission, boolean animDistanceRate) {
        if (emission.get("distanceMode").result().isEmpty()) {
            var distRateOpt = emission.get("distanceRate").result();
            if (animDistanceRate || (distRateOpt.isPresent() && hasNonZeroNumberFunction(distRateOpt.get()))) {
                return emission.set("distanceMode", emission.createString("Spacing"));
            }
        }
        return emission;
    }

    private static <T> Dynamic<T> stampNoise(Dynamic<T> config) {
        return config.set("noise", fixNoise(config.get("noise").result().orElse(config.emptyMap())));
    }

    static <T> Dynamic<T> fixNoise(Dynamic<T> noise) {
        if (noise.get("legacy").result().isPresent()) return noise;
        var result = noise.set("legacy", noise.createBoolean(true));
        if (result.get("quality").result().isEmpty()) {
            result = result.set("quality", result.createString("Noise2D"));
        }
        if (result.get("position").result().isEmpty()) {
            var axis = result.emptyMap()
                    .set("type", result.createString("constant"))
                    .set("data", result.emptyMap().set("number", result.createFloat(0.1f)));
            result = result.set("position", result.createList(Stream.of(axis, axis, axis)));
        }
        if (result.get("frequency").result().isEmpty()) {
            result = result.set("frequency", result.createFloat(1f));
        }
        var remap = result.get("remap").result().orElse(result.emptyMap());
        if (remap.get("remapCurve").result().isEmpty()) {
            // read only if an override switches the remap on: a remap that is off loads none of its fields
            result = result.set("remap", remap.set("remapCurve", legacyRemapCurve(result)));
        }
        return result;
    }

    /** The pre-V7 remap default: flat at 1. */
    private static <T> Dynamic<T> legacyRemapCurve(Dynamic<T> ops) {
        var segment = ops.createList(Stream.of(0f, 1f, 1f / 3f, 1f, 2f / 3f, 1f, 1f, 1f).map(ops::createFloat));
        var data = ops.emptyMap()
                .set("min", ops.createFloat(Integer.MIN_VALUE))
                .set("max", ops.createFloat(Integer.MAX_VALUE))
                .set("lower", ops.createFloat(-1f))
                .set("upper", ops.createFloat(1f))
                .set("curves", ops.createList(Stream.of(segment)))
                .set("xAxis", ops.createString("base noise"))
                .set("yAxis", ops.createString("remap result"));
        return ops.emptyMap().set("type", ops.createString("curve")).set("data", data);
    }

    private Dynamic<?> fixRotationModule(Dynamic<?> module, boolean animated) {
        if (module.get("mode").result().isEmpty()
                && (animated || module.get("_enable").asBoolean(false))) {
            return module.set("mode", module.createString("AbsoluteAngle"));
        }
        return module;
    }

    // ---- FXInstanceObject overrides --------------------------------------------------------------

    private Dynamic<?> fixOverrides(Dynamic<?> overrides) {
        var modOpt = overrides.get("modified").result();
        if (modOpt.isEmpty()) return overrides;
        var entries = modOpt.get().asStream().toList();
        if (entries.isEmpty()) return overrides;

        Set<String> existingDistanceModes = new HashSet<>();
        Set<String> existingDelayModes = new HashSet<>();
        Set<String> existingRolModes = new HashSet<>();
        Set<String> existingRbsModes = new HashSet<>();
        Set<String> existingGravityModifiers = new HashSet<>();
        Set<String> existingGravityModes = new HashSet<>();
        Map<String, Boolean> physicsEnableOverrides = new HashMap<>();

        for (var entry : entries) {
            var path = readStringList(entry.get("path").result().orElse(null));
            int n = path.size();
            var target = entry.get("target").asString("");
            if (n >= 3 && "distanceMode".equals(path.getLast()) && "emission".equals(path.get(n - 2))) {
                existingDistanceModes.add(target + "|" + String.join("/", path.subList(0, n - 1)));
            } else if (n >= 2 && "delayMode".equals(path.getLast()) && "config".equals(path.get(n - 2))) {
                existingDelayModes.add(target + "|" + String.join("/", path.subList(0, n - 1)));
            } else if (n >= 3 && "mode".equals(path.getLast()) && "rotationOverLifetime".equals(path.get(n - 2))) {
                existingRolModes.add(target + "|" + String.join("/", path.subList(0, n - 1)));
            } else if (n >= 3 && "mode".equals(path.getLast()) && "rotationBySpeed".equals(path.get(n - 2))) {
                existingRbsModes.add(target + "|" + String.join("/", path.subList(0, n - 1)));
            } else if (n >= 2 && "gravityModifier".equals(path.getLast()) && "config".equals(path.get(n - 2))) {
                existingGravityModifiers.add(target + "|" + String.join("/", path.subList(0, n - 1)));
            } else if (n >= 2 && "gravityMode".equals(path.getLast()) && "config".equals(path.get(n - 2))) {
                existingGravityModes.add(target + "|" + String.join("/", path.subList(0, n - 1)));
            } else if (n >= 3 && "_enable".equals(path.getLast()) && "physics".equals(path.get(n - 2))
                    && entry.get("value").result().isPresent()) {
                var cfgKey = target + "|" + String.join("/", path.subList(0, n - 2));
                physicsEnableOverrides.put(cfgKey, entry.get("value").result().get().asBoolean(false));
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
            var val = entry.get("value").result().get();
            var target = entry.get("target").asString("");
            var next = entry;
            int n = path.size();
            boolean dropEntry = false;

            if (n >= 2 && "noise".equals(path.getLast())) {
                next = entry.update("value", V6ToV7Phase1Fix::fixNoise);
            } else if (n >= 1 && "config".equals(path.getLast()) && val.get("noise").result().isPresent()) {
                next = entry.update("value", cfg -> cfg.update("noise", V6ToV7Phase1Fix::fixNoise));
            } else if (n >= 2 && "emission".equals(path.getLast())) {
                next = entry.update("value", e -> fixEmission(e, false));
            } else if (n >= 3 && "distanceRate".equals(path.getLast()) && "emission".equals(path.get(n - 2))) {
                if (hasNonZeroNumberFunction(val)) {
                    appendModeOverrideIfAbsent(entry, target, path.subList(0, n - 1), "distanceMode", "Spacing",
                            existingDistanceModes, appended);
                }
            } else if (n >= 5 && "emission".equals(path.get(n - 4))
                    && "distanceRate".equals(path.get(n - 3)) && "data".equals(path.get(n - 2))
                    && isNumberFunctionLeaf(path.getLast())) {
                if (isNonZeroNumber(val)) {
                    appendModeOverrideIfAbsent(entry, target, path.subList(0, n - 3), "distanceMode", "Spacing",
                            existingDistanceModes, appended);
                }
            } else if (n >= 2 && "startDelay".equals(path.getLast()) && "config".equals(path.get(n - 2))) {
                if (hasNonZeroNumberFunction(val)) {
                    appendModeOverrideIfAbsent(entry, target, path.subList(0, n - 1), "delayMode", "Particle",
                            existingDelayModes, appended);
                }
            } else if (n >= 4 && "config".equals(path.get(n - 4))
                    && "startDelay".equals(path.get(n - 3)) && "data".equals(path.get(n - 2))
                    && isNumberFunctionLeaf(path.getLast())) {
                if (isNonZeroNumber(val)) {
                    appendModeOverrideIfAbsent(entry, target, path.subList(0, n - 3), "delayMode", "Particle",
                            existingDelayModes, appended);
                }
            } else if (n >= 2 && "rotationOverLifetime".equals(path.getLast())) {
                next = entry.update("value", m -> fixRotationModule(m, false));
            } else if (n >= 2 && "rotationBySpeed".equals(path.getLast())) {
                next = entry.update("value", m -> fixRotationModule(m, false));
            } else if (n >= 3 && "rotationOverLifetime".equals(path.get(n - 2))
                    && (("_enable".equals(path.getLast()) && val.asBoolean(false))
                    || isRotationField(path.getLast()))) {
                appendModeOverrideIfAbsent(entry, target, path.subList(0, n - 1), "mode", "AbsoluteAngle",
                        existingRolModes, appended);
            } else if (n >= 5 && "rotationOverLifetime".equals(path.get(n - 4))
                    && isRotationField(path.get(n - 3)) && "data".equals(path.get(n - 2))
                    && isNumberFunctionLeaf(path.getLast())) {
                appendModeOverrideIfAbsent(entry, target, path.subList(0, n - 3), "mode", "AbsoluteAngle",
                        existingRolModes, appended);
            } else if (n >= 3 && "rotationBySpeed".equals(path.get(n - 2))
                    && (("_enable".equals(path.getLast()) && val.asBoolean(false))
                    || isRotationField(path.getLast()))) {
                appendModeOverrideIfAbsent(entry, target, path.subList(0, n - 1), "mode", "AbsoluteAngle",
                        existingRbsModes, appended);
            } else if (n >= 5 && "rotationBySpeed".equals(path.get(n - 4))
                    && isRotationField(path.get(n - 3)) && "data".equals(path.get(n - 2))
                    && isNumberFunctionLeaf(path.getLast())) {
                appendModeOverrideIfAbsent(entry, target, path.subList(0, n - 3), "mode", "AbsoluteAngle",
                        existingRbsModes, appended);
            } else if (n >= 2 && "physics".equals(path.getLast())) {
                boolean enabled = val.get("_enable").asBoolean(false);
                var cfgPrefix = path.subList(0, n - 1);
                if (enabled) {
                    appendModeOverrideIfAbsent(entry, target, cfgPrefix, "gravityMode", "Legacy",
                            existingGravityModes, appended);
                }
                var gravOpt = val.get("gravity").result();
                if (gravOpt.isPresent()) {
                    var cfgKey = target + "|" + String.join("/", cfgPrefix);
                    if (enabled && existingGravityModifiers.add(cfgKey)) {
                        var gmPath = new ArrayList<>(cfgPrefix);
                        gmPath.add("gravityModifier");
                        appended.add(entry.emptyMap()
                                .set("target", entry.createString(target))
                                .set("path", entry.createList(gmPath.stream().map(entry::createString)))
                                .set("value", scaleNumberFunction(gravOpt.get(), LEGACY_GRAVITY_TO_UNITY)));
                    }
                    next = entry.set("value", val.remove("gravity"));
                }
            } else if (n >= 3 && "_enable".equals(path.getLast()) && "physics".equals(path.get(n - 2))) {
                if (val.asBoolean(false)) {
                    appendModeOverrideIfAbsent(entry, target, path.subList(0, n - 2), "gravityMode", "Legacy",
                            existingGravityModes, appended);
                }
            } else if (n >= 3 && "gravity".equals(path.getLast()) && "physics".equals(path.get(n - 2))) {
                var cfgPrefix = path.subList(0, n - 2);
                var cfgKey = target + "|" + String.join("/", cfgPrefix);
                if (Boolean.FALSE.equals(physicsEnableOverrides.get(cfgKey))) {
                    dropEntry = true;
                } else {
                    appendModeOverrideIfAbsent(entry, target, cfgPrefix, "gravityMode", "Legacy",
                            existingGravityModes, appended);
                    var gmPath = new ArrayList<>(cfgPrefix);
                    gmPath.add("gravityModifier");
                    next = entry.set("path", entry.createList(gmPath.stream().map(entry::createString)))
                            .set("value", scaleNumberFunction(val, LEGACY_GRAVITY_TO_UNITY));
                }
            } else if (n >= 5 && "physics".equals(path.get(n - 4))
                    && "gravity".equals(path.get(n - 3)) && "data".equals(path.get(n - 2))
                    && isNumberFunctionLeaf(path.getLast())) {
                var cfgPrefix = path.subList(0, n - 4);
                var cfgKey = target + "|" + String.join("/", cfgPrefix);
                if (Boolean.FALSE.equals(physicsEnableOverrides.get(cfgKey))) {
                    dropEntry = true;
                } else {
                    appendModeOverrideIfAbsent(entry, target, cfgPrefix, "gravityMode", "Legacy",
                            existingGravityModes, appended);
                    var gmPath = new ArrayList<>(cfgPrefix);
                    gmPath.add("gravityModifier");
                    gmPath.add("data");
                    gmPath.add(path.getLast());
                    next = entry.set("path", entry.createList(gmPath.stream().map(entry::createString)))
                            .set("value", scaleNumericDynamic(val, LEGACY_GRAVITY_TO_UNITY));
                }
            }

            if (!dropEntry) {
                updated.add(next);
            }
        }
        updated.addAll(appended);
        return overrides.set("modified", overrides.createList(updated.stream()));
    }

    private static boolean isRotationField(String field) {
        return "roll".equals(field) || "pitch".equals(field) || "yaw".equals(field);
    }

    private static void appendModeOverrideIfAbsent(Dynamic<?> template, String target, List<String> prefix,
                                                   String modeField, String modeValue,
                                                   Set<String> seenKeys, List<Dynamic<?>> appended) {
        var key = target + "|" + String.join("/", prefix);
        if (seenKeys.add(key)) {
            var modePath = new ArrayList<>(prefix);
            modePath.add(modeField);
            var modeEntry = template.emptyMap()
                    .set("target", template.createString(target))
                    .set("path", template.createList(modePath.stream().map(template::createString)))
                    .set("value", template.createString(modeValue));
            appended.add(modeEntry);
        }
    }

    // ---- Timeline inspection & physics.gravity migration -----------------------------------------

    private static void collectAnimatedTargets(Dynamic<?> timeline, AnimatedFlags flags) {
        var tracksOpt = timeline.get("tracks").result();
        if (tracksOpt.isEmpty()) return;
        tracksOpt.get().asStream().forEach(entry -> collectTrackTargets(entry, flags));
    }

    private static void collectTrackTargets(Dynamic<?> entry, AnimatedFlags flags) {
        var dataOpt = entry.get("data").result();
        if (dataOpt.isEmpty()) return;
        var data = dataOpt.get();
        data.get("children").result().ifPresent(children ->
                children.asStream().forEach(child -> collectTrackTargets(child, flags)));

        var targetId = readUuid(data.get("target").result().orElse(null));
        var propsOpt = data.get("properties").result();
        if (targetId == null || propsOpt.isEmpty()) return;
        propsOpt.get().asStream().forEach(prop -> {
            if (!"config".equals(prop.get("type").asString(""))) return;
            var path = prop.get("path").asString("");
            switch (path) {
                case "emission.distanceRate" -> flags.distanceRate.add(targetId);
                case "startDelay" -> flags.startDelay.add(targetId);
                case "rotationOverLifetime.enable", "rotationOverLifetime.roll",
                     "rotationOverLifetime.pitch", "rotationOverLifetime.yaw" -> flags.rotationOverLifetime.add(targetId);
                case "rotationBySpeed.enable", "rotationBySpeed.roll",
                     "rotationBySpeed.pitch", "rotationBySpeed.yaw" -> flags.rotationBySpeed.add(targetId);
                case "physics.enable" -> flags.physicsEnable.add(targetId);
                case "physics.gravity" -> flags.physicsGravity.add(targetId);
            }
        });
    }

    private static Dynamic<?> fixTimeline(Dynamic<?> timeline, Set<UUID> knownTargets, Set<UUID> physicsEnabledTargets,
                                          Set<UUID> physicsEnableAnimated) {
        if (timeline.get("tracks").result().isEmpty()) return timeline;
        return timeline.update("tracks", tracks ->
                tracks.createList(tracks.asStream().map(entry ->
                        fixTrack(entry, knownTargets, physicsEnabledTargets, physicsEnableAnimated))));
    }

    private static Dynamic<?> fixTrack(Dynamic<?> entry, Set<UUID> knownTargets, Set<UUID> physicsEnabledTargets,
                                       Set<UUID> physicsEnableAnimated) {
        if (entry.get("data").result().isEmpty()) return entry;
        return entry.update("data", data -> {
            var next = data;
            if (next.get("children").result().isPresent()) {
                next = next.update("children", children ->
                        children.createList(children.asStream().map(child ->
                                fixTrack(child, knownTargets, physicsEnabledTargets, physicsEnableAnimated))));
            }
            var propsOpt = next.get("properties").result();
            if (propsOpt.isEmpty()) return next;
            var targetId = readUuid(next.get("target").result().orElse(null));
            // an object an FX instance places lives in another file: keep its track; PlacedStamps stamps its mode
            boolean physicsActive = targetId == null
                    || !knownTargets.contains(targetId)
                    || physicsEnabledTargets.contains(targetId)
                    || physicsEnableAnimated.contains(targetId);
            var props = propsOpt.get().asStream().toList();
            boolean hasGravityModifierAlready = props.stream().anyMatch(p ->
                    "config".equals(p.get("type").asString("")) && "gravityModifier".equals(p.get("path").asString("")));
            List<Dynamic<?>> migrated = new ArrayList<>(props.size());
            for (var prop : props) {
                if ("config".equals(prop.get("type").asString("")) && "physics.gravity".equals(prop.get("path").asString(""))) {
                    if (physicsActive && !hasGravityModifierAlready) {
                        migrated.add(migrateTimelineGravityProperty(prop));
                    }
                    // otherwise dropped: physics was off, or the track already drives gravityModifier
                } else {
                    migrated.add(prop);
                }
            }
            return next.set("properties", next.createList(migrated.stream()));
        });
    }

    private static Dynamic<?> migrateTimelineGravityProperty(Dynamic<?> prop) {
        var next = prop.set("path", prop.createString("gravityModifier"))
                .set("label", prop.createString("ParticleConfig.gravityModifier"));
        if (next.get("base").result().isPresent()) {
            next = next.update("base", base ->
                    base.createList(base.asStream().map(v -> scaleNumericDynamic(v, LEGACY_GRAVITY_TO_UNITY))));
        }
        if (next.get("rangeMin").result().isPresent()) {
            next = next.update("rangeMin", v -> scaleNumericDynamic(v, LEGACY_GRAVITY_TO_UNITY));
        }
        if (next.get("rangeMax").result().isPresent()) {
            next = next.update("rangeMax", v -> scaleNumericDynamic(v, LEGACY_GRAVITY_TO_UNITY));
        }
        if (next.get("channels").result().isPresent()) {
            next = next.update("channels", channels ->
                    channels.createList(channels.asStream().map(V6ToV7Phase1Fix::scaleEcbCurvesY)));
        }
        if (next.get("curveClips").result().isPresent()) {
            next = next.update("curveClips", channels ->
                    channels.createList(channels.asStream().map(clips ->
                            clips.createList(clips.asStream().map(clip ->
                                    clip.get("curve").result().isPresent()
                                            ? clip.update("curve", c -> scaleNumberFunction(c, LEGACY_GRAVITY_TO_UNITY))
                                            : clip)))));
        }
        if (next.get("exprClips").result().isPresent()) {
            next = next.update("exprClips", channels ->
                    channels.createList(channels.asStream().map(clips ->
                            clips.createList(clips.asStream().map(clip -> {
                                var expr = clip.get("expr").asString("");
                                if (expr.isBlank()) return clip;
                                return clip.set("expr", clip.createString("(" + expr + ") * " + LEGACY_GRAVITY_TO_UNITY));
                            })))));
        }
        return next;
    }

    /** The y values (odd indices) of every segment of a timeline channel. */
    private static Dynamic<?> scaleEcbCurvesY(Dynamic<?> segments) {
        return segments.createList(segments.asStream().map(seg -> {
            var elems = seg.asStream().toList();
            if (elems.size() != 8) return seg;
            List<Dynamic<?>> scaled = new ArrayList<>(8);
            for (int i = 0; i < 8; i++) {
                scaled.add((i & 1) == 1 ? scaleNumericDynamic(elems.get(i), LEGACY_GRAVITY_TO_UNITY) : elems.get(i));
            }
            // a handle one step off its end point's y makes a step (LegacyCurves); scaled, the two can round together
            keepApart(elems, scaled, 3, 1);
            keepApart(elems, scaled, 5, 7);
            return seg.createList(scaled.stream());
        }));
    }

    private static void keepApart(List<? extends Dynamic<?>> before, List<Dynamic<?>> after, int handle, int key) {
        var handleBefore = before.get(handle).asNumber().result();
        var keyBefore = before.get(key).asNumber().result();
        var handleAfter = after.get(handle).asNumber().result();
        var keyAfter = after.get(key).asNumber().result();
        if (handleBefore.isEmpty() || keyBefore.isEmpty() || handleAfter.isEmpty() || keyAfter.isEmpty()) return;
        float h = handleBefore.get().floatValue(), k = keyBefore.get().floatValue();
        float scaledKey = keyAfter.get().floatValue();
        if (h != k && handleAfter.get().floatValue() == scaledKey) {
            // the factor is positive, so the handle stays on the side it was on
            after.set(handle, after.get(handle).createFloat(LegacyCurves.beside(scaledKey, h > k)));
        }
    }

    // ---- NumberFunction scaling & helpers --------------------------------------------------------

    public static Dynamic<?> scaleNumberFunction(Dynamic<?> nf, float factor) {
        var type = nf.get("type").asString("");
        if (nf.get("data").result().isEmpty()) return nf;
        return nf.update("data", data -> switch (type) {
            case "constant" -> data.get("number").result().isPresent()
                    ? data.update("number", v -> scaleNumericDynamic(v, factor))
                    : data;
            case "random_constant" -> {
                var d = data;
                if (d.get("a").result().isPresent()) d = d.update("a", v -> scaleNumericDynamic(v, factor));
                if (d.get("b").result().isPresent()) d = d.update("b", v -> scaleNumericDynamic(v, factor));
                yield d;
            }
            case "curve", "random_curve" -> {
                var d = data;
                float newLower = 0f, newUpper = 0f;
                boolean hasLower = d.get("lower").result().isPresent();
                boolean hasUpper = d.get("upper").result().isPresent();
                if (hasLower) {
                    newLower = d.get("lower").asFloat(0f) * factor;
                    d = d.set("lower", d.createFloat(newLower));
                }
                if (hasUpper) {
                    newUpper = d.get("upper").asFloat(0f) * factor;
                    d = d.set("upper", d.createFloat(newUpper));
                }
                if (d.get("min").result().isPresent() && hasLower) {
                    float min = d.get("min").asFloat(-Float.MAX_VALUE);
                    if (newLower < min) d = d.set("min", d.createFloat(newLower));
                }
                if (d.get("max").result().isPresent() && hasUpper) {
                    float max = d.get("max").asFloat(Float.MAX_VALUE);
                    if (newUpper > max) d = d.set("max", d.createFloat(newUpper));
                }
                yield d;
            }
            default -> data;
        });
    }

    private static <T> Dynamic<T> scaleNumericDynamic(Dynamic<T> value, float factor) {
        return value.asNumber().result()
                .map(n -> value.createFloat((float) (n.doubleValue() * factor)))
                .orElse(value);
    }

    private static boolean hasNonZeroNumberFunction(Dynamic<?> nf) {
        var type = nf.get("type").asString("");
        var dataOpt = nf.get("data").result();
        if (dataOpt.isEmpty()) return false;
        var data = dataOpt.get();
        return switch (type) {
            case "constant" -> isNonZeroField(data, "number");
            case "random_constant" -> isNonZeroField(data, "a") || isNonZeroField(data, "b");
            case "curve", "random_curve" -> isNonZeroField(data, "lower") || isNonZeroField(data, "upper");
            default -> true;
        };
    }

    private static boolean isNonZeroField(Dynamic<?> map, String key) {
        return map.get(key).result().map(V6ToV7Phase1Fix::isNonZeroNumber).orElse(false);
    }

    private static boolean isNonZeroNumber(Dynamic<?> value) {
        return value.asNumber().result().map(n -> n.doubleValue() != 0.0).orElse(false);
    }

    private static boolean isNumberFunctionLeaf(String key) {
        return "number".equals(key) || "a".equals(key) || "b".equals(key)
                || "lower".equals(key) || "upper".equals(key);
    }

    @Nullable
    static UUID readUuid(@Nullable Dynamic<?> raw) {
        if (raw == null) return null;
        var intsOpt = raw.asIntStreamOpt().result();
        if (intsOpt.isPresent()) {
            int[] arr = intsOpt.get().toArray();
            if (arr.length == 4) {
                long msb = ((long) arr[0] << 32) | (arr[1] & 0xFFFFFFFFL);
                long lsb = ((long) arr[2] << 32) | (arr[3] & 0xFFFFFFFFL);
                return new UUID(msb, lsb);
            }
        }
        var strOpt = raw.asString().result();
        if (strOpt.isPresent()) {
            try {
                return UUID.fromString(strOpt.get());
            } catch (IllegalArgumentException ignored) {
            }
        }
        return null;
    }

    private static List<String> readStringList(@Nullable Dynamic<?> list) {
        if (list == null) return List.of();
        return list.asStream().map(d -> d.asString("")).toList();
    }
}
