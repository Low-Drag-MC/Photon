package com.lowdragmc.photon.client.gameobject.emitter.data.fixer;

import com.mojang.datafixers.DataFix;
import com.mojang.datafixers.TypeRewriteRule;
import com.mojang.datafixers.schemas.Schema;
import com.mojang.serialization.Dynamic;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static com.mojang.datafixers.DSL.remainderFinder;

/**
 * V7 → V8: keeps V1–V7 saves behaving as before; explicit values are left alone:
 * <ul>
 *   <li>mesh shapes: {@code useNormals = useMeshColors = false} (they emitted radially, untinted);</li>
 *   <li>sub-emitter entries: {@code followParent = false}, {@code inheritMode = Emitter} when an inherit flag is
 *       set, {@code emitProbability = 0} when absent (the old default); {@code inheritLifetime}, which never
 *       applied, is cleared, and {@code legacyDuration = true} keeps {@code inheritDuration} off particle
 *       emitters;</li>
 *   <li>trails, enabled or timeline-animated: {@code worldSpace = true}; every trail, of a particle or a Trail
 *       emitter: {@code lifetimeMode = PerVertex} (each vertex kept the lifetime it was recorded with).</li>
 * </ul>
 */
public final class V7ToV8Phase2Fix extends DataFix {
    private static final String TRAIL_EMITTER_TYPE = "trail_emitter";
    private static final String PER_VERTEX = "PerVertex";

    public V7ToV8Phase2Fix(Schema outputSchema) {
        super(outputSchema, true);
    }

    @Override
    protected TypeRewriteRule makeRule() {
        return fixTypeEverywhereTyped("v7_to_v8_phase2_fix",
                getInputSchema().getType(PhotonReferences.FX_PROJECT),
                typed -> typed.update(remainderFinder(), this::fixStructure));
    }

    private Dynamic<?> fixStructure(Dynamic<?> dynamic) {
        return dynamic.update("fx", fx -> fx.update("fxData", this::fixFxData));
    }

    private Dynamic<?> fixFxData(Dynamic<?> fxData) {
        Set<UUID> trailsAnimated = new HashSet<>();
        fxData.get("timeline").result().ifPresent(timeline -> collectTrailsAnimated(timeline, trailsAnimated));

        if (fxData.get("fxObjects").result().isEmpty()) {
            return fxData;
        }
        var result = fxData.update("fxObjects", fxObjects ->
                fxObjects.createList(fxObjects.asStream().map(obj -> fixFXObject(obj, trailsAnimated))));
        var placed = new PlacedStamps();
        trailsAnimated.forEach(id -> placed.add(id, List.of("config", "trails", "worldSpace"), d -> d.createBoolean(true)));
        return placed.apply(result);
    }

    private Dynamic<?> fixFXObject(Dynamic<?> fxObject, Set<UUID> trailsAnimated) {
        boolean trailEmitter = TRAIL_EMITTER_TYPE.equals(fxObject.get("type").asString(""));
        return fxObject.update("data", data -> {
            var result = data;
            var objectId = readUuid(result.get("transform").get("id").result().orElse(null));
            if (result.get("config").result().isPresent()) {
                result = result.update("config", cfg -> {
                    var fixed = fixConfig(cfg, objectId != null && trailsAnimated.contains(objectId));
                    return trailEmitter ? withPerVertex(fixed) : fixed;
                });
            }
            if (result.get("overrides").result().isPresent()) {
                result = result.update("overrides", this::fixOverrides);
            }
            return result;
        });
    }

    private Dynamic<?> fixConfig(Dynamic<?> config, boolean trailsAnimated) {
        var result = config;
        if (result.get("shape").result().isPresent()) {
            result = result.update("shape", this::fixShape);
        }
        if (result.get("subEmitters").result().isPresent()) {
            result = result.update("subEmitters", this::fixSubEmitters);
        }
        if (result.get("trails").result().isPresent()) {
            result = result.update("trails", trails -> fixTrails(trails, trailsAnimated));
        } else if (trailsAnimated) {
            result = result.set("trails", withPerVertex(result.emptyMap().set("worldSpace", result.createBoolean(true))));
        }
        return result;
    }

    private Dynamic<?> fixShape(Dynamic<?> shapeSetting) {
        if (shapeSetting.get("shape").result().isEmpty()) {
            return shapeSetting;
        }
        return shapeSetting.update("shape", this::fixInnerShape);
    }

    private Dynamic<?> fixInnerShape(Dynamic<?> innerShape) {
        if (!"mesh".equals(innerShape.get("type").asString(""))) {
            return innerShape;
        }
        var dataOpt = innerShape.get("data").result();
        Dynamic<?> data = dataOpt.isPresent() ? dataOpt.get() : innerShape.emptyMap();
        boolean changed = false;
        if (data.get("useNormals").result().isEmpty()) {
            data = data.set("useNormals", data.createBoolean(false));
            changed = true;
        }
        if (data.get("useMeshColors").result().isEmpty()) {
            data = data.set("useMeshColors", data.createBoolean(false));
            changed = true;
        }
        return changed ? innerShape.set("data", data) : innerShape;
    }

    private Dynamic<?> fixSubEmitters(Dynamic<?> subEmitters) {
        if (subEmitters.get("emitters").result().isEmpty()) {
            return subEmitters;
        }
        return subEmitters.update("emitters", this::fixSubEmittersContainer);
    }

    private Dynamic<?> fixSubEmittersContainer(Dynamic<?> container) {
        if (container.get("payload").result().isPresent()) {
            return container.update("payload", list ->
                    list.createList(list.asStream().map(this::fixSubEmitterEntry)));
        }
        var listResult = container.asListOpt(d -> d).result();
        if (listResult.isPresent()) {
            return container.createList(listResult.get().stream().map(this::fixSubEmitterEntry));
        }
        return container;
    }

    private Dynamic<?> fixSubEmitterEntry(Dynamic<?> entry) {
        var next = entry;
        if (next.get("followParent").result().isEmpty()) {
            next = next.set("followParent", next.createBoolean(false));
        }
        if (next.get("inheritMode").result().isEmpty()) {
            // the emitter's age was set before emit() reset it, so inheritLifetime never did anything
            if (next.get("inheritLifetime").asBoolean(false)) {
                next = next.set("inheritLifetime", next.createBoolean(false));
            }
            if (hasLegacyEmitterInherit(next)) {
                next = next.set("inheritMode", next.createString("Emitter"));
            }
            if (next.get("inheritDuration").asBoolean(false)) {
                next = next.set("legacyDuration", next.createBoolean(true));
            }
        }
        if (next.get("emitProbability").result().isEmpty()) {
            next = next.set("emitProbability", zeroConstant(next));
        }
        return next;
    }

    private static boolean hasLegacyEmitterInherit(Dynamic<?> entry) {
        return entry.get("inheritColor").asBoolean(false)
                || entry.get("inheritSize").asBoolean(false)
                || entry.get("inheritRotation").asBoolean(false);
    }

    private static Dynamic<?> zeroConstant(Dynamic<?> ops) {
        return ops.emptyMap()
                .set("type", ops.createString("constant"))
                .set("data", ops.emptyMap().set("number", ops.createFloat(0f)));
    }

    private Dynamic<?> fixTrails(Dynamic<?> trails, boolean trailsAnimated) {
        var result = withPerVertex(trails);
        if (result.get("worldSpace").result().isEmpty()
                && (trailsAnimated || result.get("_enable").asBoolean(false))) {
            return result.set("worldSpace", result.createBoolean(true));
        }
        return result;
    }

    private static Dynamic<?> withPerVertex(Dynamic<?> trails) {
        return trails.get("lifetimeMode").result().isPresent() ? trails
                : trails.set("lifetimeMode", trails.createString(PER_VERTEX));
    }

    private Dynamic<?> fixOverrides(Dynamic<?> overrides) {
        var modOpt = overrides.get("modified").result();
        if (modOpt.isEmpty()) return overrides;
        var entries = modOpt.get().asStream().toList();
        if (entries.isEmpty()) return overrides;

        Set<String> existingTrailWorldSpace = new HashSet<>();
        Set<String> existingTrailLifetimeModes = new HashSet<>();
        Set<String> existingInheritModes = new HashSet<>();
        Set<String> existingLegacyDurations = new HashSet<>();
        for (var entry : entries) {
            var path = readStringList(entry.get("path").result().orElse(null));
            int n = path.size();
            var target = entry.get("target").asString("");
            if (n >= 3 && "worldSpace".equals(path.getLast()) && "trails".equals(path.get(n - 2))) {
                existingTrailWorldSpace.add(target + "|" + String.join("/", path.subList(0, n - 1)));
            } else if (n >= 3 && "lifetimeMode".equals(path.getLast()) && "trails".equals(path.get(n - 2))) {
                existingTrailLifetimeModes.add(target + "|" + String.join("/", path.subList(0, n - 1)));
            } else if (n >= 3 && "inheritMode".equals(path.getLast()) && isSubEmitterEntry(path.subList(0, n - 1))) {
                existingInheritModes.add(target + "|" + String.join("/", path.subList(0, n - 1)));
            } else if (n >= 3 && "legacyDuration".equals(path.getLast()) && isSubEmitterEntry(path.subList(0, n - 1))) {
                existingLegacyDurations.add(target + "|" + String.join("/", path.subList(0, n - 1)));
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

            if (n >= 2 && "shape".equals(path.getLast()) && "config".equals(path.get(n - 2))) {
                next = entry.update("value", this::fixShape);
            } else if (n >= 3 && "shape".equals(path.getLast()) && "shape".equals(path.get(n - 2))) {
                next = entry.update("value", this::fixInnerShape);
            } else if (n >= 2 && "subEmitters".equals(path.getLast()) && "config".equals(path.get(n - 2))) {
                next = entry.update("value", this::fixSubEmitters);
            } else if (n >= 3 && "emitters".equals(path.getLast()) && "subEmitters".equals(path.get(n - 2))) {
                next = entry.update("value", this::fixSubEmittersContainer);
            } else if (n >= 4 && "payload".equals(path.getLast()) && "emitters".equals(path.get(n - 2))) {
                next = entry.update("value", list -> list.createList(list.asStream().map(this::fixSubEmitterEntry)));
            } else if (isSubEmitterEntry(path)) {
                next = entry.update("value", this::fixSubEmitterEntry);
            } else if (n >= 5 && isSubEmitterEntry(path.subList(0, n - 1))) {
                var field = path.getLast();
                if ("inheritLifetime".equals(field) && val.asBoolean(false)) {
                    next = entry.set("value", val.createBoolean(false));
                } else if (("inheritColor".equals(field) || "inheritSize".equals(field) || "inheritRotation".equals(field))
                        && val.asBoolean(false)) {
                    appendStringOverrideIfAbsent(entry, target, path.subList(0, n - 1), "inheritMode", "Emitter",
                            existingInheritModes, appended);
                } else if ("inheritDuration".equals(field) && val.asBoolean(false)) {
                    appendBooleanOverrideIfAbsent(entry, target, path.subList(0, n - 1), "legacyDuration", true,
                            existingLegacyDurations, appended);
                }
            } else if (n >= 2 && "trails".equals(path.getLast()) && "config".equals(path.get(n - 2))) {
                next = entry.update("value", t -> fixTrails(t, false));
            } else if (n >= 3 && "trails".equals(path.get(n - 2)) && "_enable".equals(path.getLast())
                    && val.asBoolean(false)) {
                appendBooleanOverrideIfAbsent(entry, target, path.subList(0, n - 1), "worldSpace", true,
                        existingTrailWorldSpace, appended);
                appendStringOverrideIfAbsent(entry, target, path.subList(0, n - 1), "lifetimeMode", PER_VERTEX,
                        existingTrailLifetimeModes, appended);
            }
            updated.add(next);
        }

        if (!appended.isEmpty()) {
            updated.addAll(appended);
        }
        return overrides.set("modified", overrides.createList(updated.stream()));
    }

    /** {@code .../subEmitters/emitters/payload/<i>} or the older {@code .../subEmitters/emitters/<i>}. */
    private static boolean isSubEmitterEntry(List<String> path) {
        int n = path.size();
        if (n < 4 || !isIndex(path.getLast())) return false;
        if ("payload".equals(path.get(n - 2))) {
            return n >= 5 && "emitters".equals(path.get(n - 3)) && "subEmitters".equals(path.get(n - 4));
        }
        return "emitters".equals(path.get(n - 2)) && "subEmitters".equals(path.get(n - 3));
    }

    private static boolean isIndex(String segment) {
        return !segment.isEmpty() && segment.chars().allMatch(Character::isDigit);
    }

    private static void appendStringOverrideIfAbsent(Dynamic<?> template, String target, List<String> prefix,
                                                     String key, String value, Set<String> existing,
                                                     List<Dynamic<?>> out) {
        var id = target + "|" + String.join("/", prefix);
        if (!existing.add(id)) return;
        var fullPath = new ArrayList<String>(prefix.size() + 1);
        fullPath.addAll(prefix);
        fullPath.add(key);
        out.add(template.emptyMap()
                .set("target", template.createString(target))
                .set("path", template.createList(fullPath.stream().map(template::createString)))
                .set("value", template.createString(value)));
    }

    private static void appendBooleanOverrideIfAbsent(Dynamic<?> template, String target, List<String> prefix,
                                                      String key, boolean value, Set<String> existing,
                                                      List<Dynamic<?>> out) {
        var id = target + "|" + String.join("/", prefix);
        if (!existing.add(id)) return;
        var fullPath = new ArrayList<String>(prefix.size() + 1);
        fullPath.addAll(prefix);
        fullPath.add(key);
        out.add(template.emptyMap()
                .set("target", template.createString(target))
                .set("path", template.createList(fullPath.stream().map(template::createString)))
                .set("value", template.createBoolean(value)));
    }

    private static void collectTrailsAnimated(Dynamic<?> timeline, Set<UUID> trailsAnimated) {
        timeline.get("tracks").result().ifPresent(tracks ->
                tracks.asStream().forEach(track -> collectTrailsAnimatedFromTrack(track, trailsAnimated)));
    }

    private static void collectTrailsAnimatedFromTrack(Dynamic<?> entry, Set<UUID> trailsAnimated) {
        var dataOpt = entry.get("data").result();
        if (dataOpt.isEmpty()) return;
        var data = dataOpt.get();
        data.get("children").result().ifPresent(children ->
                children.asStream().forEach(child -> collectTrailsAnimatedFromTrack(child, trailsAnimated)));

        var targetId = readUuid(data.get("target").result().orElse(null));
        var propsOpt = data.get("properties").result();
        if (targetId == null || propsOpt.isEmpty()) return;
        propsOpt.get().asStream().forEach(prop -> {
            if (!"config".equals(prop.get("type").asString(""))) return;
            var path = prop.get("path").asString("");
            if (path.startsWith("trails.")) {
                trailsAnimated.add(targetId);
            }
        });
    }

    @Nullable
    private static UUID readUuid(@Nullable Dynamic<?> raw) {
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
