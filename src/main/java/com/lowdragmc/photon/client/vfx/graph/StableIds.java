package com.lowdragmc.photon.client.vfx.graph;

import java.util.Locale;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Gives a graph built in code the same ids every time. They end up in the kernels: with others after every start the
 * driver would never find one among those it has built before, and random numbers would come out differently.
 */
public final class StableIds {
    private static final Pattern ID = Pattern.compile("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}");
    private final Map<UUID, UUID> given = new HashMap<>();

    private StableIds() {
    }

    /** @param name another one for every graph */
    public static CompoundTag of(CompoundTag graph, String name) {
        var ids = new StableIds();
        ids.collect(graph, name);
        return (CompoundTag) ids.stable(graph);
    }

    private void collect(Tag tag, String name) {
        if (tag instanceof ListTag list) {
            for (var each : list) collect(each, name);
        } else if (tag instanceof CompoundTag compound) {
            for (var key : new TreeSet<>(compound.getAllKeys())) {
                if (key.toLowerCase(Locale.ROOT).endsWith("uid")) {
                    var id = compound.hasUUID(key) ? compound.getUUID(key)
                            : ID.matcher(compound.getString(key)).matches() ? UUID.fromString(compound.getString(key)) : null;
                    if (id != null) given.putIfAbsent(id, UUID.nameUUIDFromBytes((name + "/" + given.size()).getBytes(StandardCharsets.UTF_8)));
                }
                collect(compound.get(key), name);
            }
        }
    }

    private UUID stable(UUID id) {
        return given.getOrDefault(id, id);
    }

    private String stable(String text) {
        return ID.matcher(text).replaceAll(id -> stable(UUID.fromString(id.group())).toString());
    }

    private Tag stable(Tag tag) {
        return switch (tag) {
            case CompoundTag compound -> {
                var stable = new CompoundTag();
                for (var key : compound.getAllKeys()) stable.put(stable(key), stable(compound.get(key)));
                yield stable;
            }
            case ListTag list -> {
                var stable = new ListTag();
                for (var each : list) stable.add(stable(each));
                yield stable;
            }
            case StringTag string -> StringTag.valueOf(stable(string.getAsString()));
            case IntArrayTag ints when ints.size() == 4 -> new IntArrayTag(UUIDUtil.uuidToIntArray(stable(UUIDUtil.uuidFromIntArray(ints.getAsIntArray()))));
            default -> tag;
        };
    }
}
