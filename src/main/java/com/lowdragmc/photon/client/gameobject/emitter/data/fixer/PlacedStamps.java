package com.lowdragmc.photon.client.gameobject.emitter.data.fixer;

import com.lowdragmc.photon.client.fx.instance.InstanceIds;
import com.lowdragmc.photon.client.fx.instance.InstanceTags;
import com.mojang.serialization.Dynamic;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/**
 * Stamps for objects an FX instance places, which this effect's timeline animates but whose data lives in the
 * source file. With one instance they become its overrides (source id = placed id ^ instance id); with several
 * the owner is unknown here, so the baker applies them by placed id ({@link InstanceTags#PENDING_STAMPS}).
 */
final class PlacedStamps {
    private static final String INSTANCE_TYPE = "fx_instance";

    record Stamp(List<String> path, Function<Dynamic<?>, Dynamic<?>> value) {
    }

    private final Map<UUID, List<Stamp>> stamps = new LinkedHashMap<>();

    void add(UUID target, List<String> path, Function<Dynamic<?>, Dynamic<?>> value) {
        stamps.computeIfAbsent(target, key -> new ArrayList<>()).add(new Stamp(path, value));
    }

    @SuppressWarnings("unchecked")
    <T> Dynamic<T> apply(Dynamic<T> fxData) {
        if (stamps.isEmpty()) return fxData;
        List<Dynamic<T>> objects = new ArrayList<>(fxData.get("fxObjects").asList(Function.identity()));
        Set<UUID> local = new HashSet<>();
        int instanceIndex = -1;
        int instances = 0;
        for (int i = 0; i < objects.size(); i++) {
            var object = objects.get(i);
            var id = V6ToV7Phase1Fix.readUuid(object.get("data").get("transform").get("id").result().orElse(null));
            if (id != null) local.add(id);
            if (INSTANCE_TYPE.equals(object.get("type").asString(""))) {
                instances++;
                instanceIndex = i;
            }
        }
        if (instances == 0) return fxData;
        if (instances > 1) return pending(fxData, local);
        var instance = objects.get(instanceIndex);
        var instanceId = V6ToV7Phase1Fix.readUuid(instance.get("data").get("transform").get("id").result().orElse(null));
        if (instanceId == null) return fxData;

        var overrides = instance.get("data").get("overrides").result().orElse(fxData.emptyMap());
        List<Dynamic<T>> modified = new ArrayList<>(overrides.get("modified").asList(Function.identity()));
        Set<String> present = new HashSet<>();
        for (var entry : modified) {
            present.add(entry.get("target").asString("") + "|"
                    + String.join("/", entry.get("path").asList(d -> d.asString(""))));
        }
        // an override of what the instance does not place would never apply, and stay listed as unused
        Set<UUID> removed = new HashSet<>();
        for (var saved : overrides.get("removed").asList(d -> d.asString(""))) {
            var id = InstanceIds.parse(saved);
            if (id != null) removed.add(id);
        }
        boolean changed = false;
        for (var e : stamps.entrySet()) {
            if (local.contains(e.getKey())) continue;
            var sourceId = InstanceIds.xor(e.getKey(), instanceId);
            if (removed.contains(sourceId)) continue;
            var source = sourceId.toString();
            for (var stamp : e.getValue()) {
                if (!present.add(source + "|" + String.join("/", stamp.path()))) continue;
                modified.add(fxData.emptyMap()
                        .set("target", fxData.createString(source))
                        .set("path", fxData.createList(stamp.path().stream().map(fxData::createString)))
                        .set("value", (Dynamic<T>) stamp.value().apply(fxData)));
                changed = true;
            }
        }
        if (!changed) return fxData;
        var newOverrides = overrides.set("modified", fxData.createList(modified.stream()));
        objects.set(instanceIndex, instance.set("data", instance.get("data").orElseEmptyMap().set("overrides", newOverrides)));
        return fxData.set("fxObjects", fxData.createList(objects.stream()));
    }

    @SuppressWarnings("unchecked")
    private <T> Dynamic<T> pending(Dynamic<T> fxData, Set<UUID> local) {
        List<Dynamic<T>> list = new ArrayList<>(fxData.get(InstanceTags.PENDING_STAMPS).asList(Function.identity()));
        Set<String> present = new HashSet<>();
        for (var entry : list) {
            present.add(entry.get("target").asString("") + "|" + String.join("/", entry.get("path").asList(d -> d.asString(""))));
        }
        boolean changed = false;
        for (var e : stamps.entrySet()) {
            if (local.contains(e.getKey())) continue;
            var target = e.getKey().toString();
            for (var stamp : e.getValue()) {
                if (!present.add(target + "|" + String.join("/", stamp.path()))) continue;
                list.add(fxData.emptyMap()
                        .set("target", fxData.createString(target))
                        .set("path", fxData.createList(stamp.path().stream().map(fxData::createString)))
                        .set("value", (Dynamic<T>) stamp.value().apply(fxData)));
                changed = true;
            }
        }
        return changed ? fxData.set(InstanceTags.PENDING_STAMPS, fxData.createList(list.stream())) : fxData;
    }
}
