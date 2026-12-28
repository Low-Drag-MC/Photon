package com.lowdragmc.photon.client.vfx.runtime;

import com.google.common.collect.MapMaker;
import java.util.Map;
import net.minecraft.world.entity.Entity;

/** Entities that are not drawn because an effect takes their place, for as long as it says so in every frame. */
public final class HiddenEntities {
    // by identity: those of a preview can have the number of one in the world
    private static final Map<Entity, Integer> HIDDEN = new MapMaker().weakKeys().makeMap();

    private HiddenEntities() {
    }

    public static void hide(Entity entity) {
        HIDDEN.put(entity, VFXScheduler.frames());
    }

    public static boolean isHidden(Entity entity) {
        if (HIDDEN.isEmpty()) return false;
        var frame = HIDDEN.get(entity);
        if (frame == null) return false;
        // effects move on after the entities of a frame are drawn
        if (VFXScheduler.frames() - frame <= 1) return true;
        HIDDEN.remove(entity);
        return false;
    }
}
