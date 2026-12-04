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
 * V7 → V8: preserves legacy V1–V7 particle emitter behavior across Phase 2 Unity-parity defaults:
 * <ol>
 *   <li><b>Mesh shape (2A):</b> V8 defaults {@code useNormals = true} and {@code useMeshColors = true}.
 *       Legacy V1–V7 mesh shapes emitted radially without normals or vertex-color tinting; unset flags
 *       are stamped {@code false}.</li>
 *   <li><b>SubEmitters (2B):</b> V8 defaults {@code followParent = true} (for Birth),
 *       {@code inheritMode = Particle}, and {@code emitProbability = 1}. Legacy V1–V7 entries without
 *       explicit values are stamped {@code followParent = false}, {@code inheritMode = "Emitter"}
 *       (when any inherit flag is set), and {@code emitProbability = constant(0)} if absent.</li>
 *   <li><b>Trails (2C):</b> V8 defaults {@code trails.worldSpace = false} (Unity parity). Legacy
 *       V1–V7 emitters with Trails enabled (or animated on the Timeline, or overridden on an
 *       {@code FXInstanceObject}) and without an explicit {@code worldSpace} are stamped
 *       {@code worldSpace = true}.</li>
 * </ol>
 */
public final class V7ToV8Phase2Fix extends DataFix {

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
        return fxData.update("fxObjects", fxObjects ->
                fxObjects.createList(fxObjects.asStream().map(obj -> fixFXObject(obj, trailsAnimated))));
    }

    private Dynamic<?> fixFXObject(Dynamic<?> fxObject, Set<UUID> trailsAnimated) {
        return fxObject.update("data", data -> {
            var result = data;
            var objectId = readUuid(result.get("transform").get("id").result().orElse(null));
            if (result.get("config").result().isPresent()) {
                result = result.update("config", cfg -> fixConfig(cfg, objectId != null && trailsAnimated.contains(objectId)));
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
            result = result.set("trails", result.emptyMap().set("worldSpace", result.createBoolean(true)));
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
        if (next.get("inheritMode").result().isEmpty() && hasLegacyEmitterInherit(next)) {
            next = next.set("inheritMode", next.createString("Emitter"));
        }
        if (next.get("emitProbability").result().isEmpty()) {
            next = next.set("emitProbability", zeroConstant(next));
        }
        return next;
    }

    private static boolean hasLegacyEmitterInherit(Dynamic<?> entry) {
        return entry.get("inheritColor").asBoolean(false)
                || entry.get("inheritSize").asBoolean(false)
                || entry.get("inheritRotation").asBoolean(false)
                || entry.get("inheritLifetime").asBoolean(false);
    }

    private static Dynamic<?> zeroConstant(Dynamic<?> ops) {
        return ops.emptyMap()
                .set("type", ops.createString("constant"))
                .set("data", ops.emptyMap().set("number", ops.createFloat(0f)));
    }

    private Dynamic<?> fixTrails(Dynamic<?> trails, boolean trailsAnimated) {
        if (trails.get("worldSpace").result().isEmpty()
                && (trailsAnimated || trails.get("_enable").asBoolean(false))) {
            return trails.set("worldSpace", trails.createBoolean(true));
        }
        return trails;
    }

    private Dynamic<?> fixOverrides(Dynamic<?> overrides) {
        var modOpt = overrides.get("modified").result();
        if (modOpt.isEmpty()) return overrides;
        var entries = modOpt.get().asStream().toList();
        if (entries.isEmpty()) return overrides;

        Set<String> existingTrailWorldSpace = new HashSet<>();
        for (var entry : entries) {
            var path = readStringList(entry.get("path").result().orElse(null));
            int n = path.size();
            var target = entry.get("target").asString("");
            if (n >= 3 && "worldSpace".equals(path.getLast()) && "trails".equals(path.get(n - 2))) {
                existingTrailWorldSpace.add(target + "|" + String.join("/", path.subList(0, n - 1)));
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
            } else if (n >= 2 && "trails".equals(path.getLast()) && "config".equals(path.get(n - 2))) {
                next = entry.update("value", t -> fixTrails(t, false));
            } else if (n >= 3 && "trails".equals(path.get(n - 2)) && "_enable".equals(path.getLast())
                    && val.asBoolean(false)) {
                appendBooleanOverrideIfAbsent(entry, target, path.subList(0, n - 1), "worldSpace", true,
                        existingTrailWorldSpace, appended);
            }
            updated.add(next);
        }

        if (!appended.isEmpty()) {
            updated.addAll(appended);
        }
        return overrides.set("modified", overrides.createList(updated.stream()));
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
