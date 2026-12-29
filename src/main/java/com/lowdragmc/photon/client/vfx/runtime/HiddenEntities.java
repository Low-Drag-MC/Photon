package com.lowdragmc.photon.client.vfx.runtime;

import com.lowdragmc.lowdraglib2.client.scene.ISceneEntityRenderHook;
import com.google.common.collect.MapMaker;
import java.lang.ref.WeakReference;
import java.util.Map;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/** Entities that are not drawn because an effect takes their place, for as long as it says so in every frame, or stands still. */
public final class HiddenEntities {
    // by identity: those of a preview can have the number of one in the world
    private static final Map<Entity, Hidden> HIDDEN = new MapMaker().weakKeys().makeMap();

    private record Hidden(int frame, @Nullable WeakReference<VFXInstance> by, double clock) {
        boolean lasts() {
            // effects move on after the entities of a frame are drawn
            if (VFXScheduler.frames() - frame <= 1) return true;
            var instance = by == null ? null : by.get();
            return instance != null && !instance.closed && instance.clock() == clock;
        }
    }

    /** For the scenes of the editor. */
    public static final ISceneEntityRenderHook IN_SCENES = new ISceneEntityRenderHook() {
        @Override
        public boolean isShown(Level world, Entity entity) {
            return !isHidden(entity);
        }
    };

    private HiddenEntities() {
    }

    /** @param by who takes its place: while its time stands still it says nothing, but the entity stays hidden */
    public static void hide(Entity entity, @Nullable VFXInstance by) {
        HIDDEN.put(entity, new Hidden(VFXScheduler.frames(), by == null ? null : new WeakReference<>(by), by == null ? 0 : by.clock()));
    }

    public static boolean isHidden(Entity entity) {
        if (HIDDEN.isEmpty()) return false;
        var hidden = HIDDEN.get(entity);
        if (hidden == null) return false;
        if (hidden.lasts()) return true;
        HIDDEN.remove(entity);
        return false;
    }
}
