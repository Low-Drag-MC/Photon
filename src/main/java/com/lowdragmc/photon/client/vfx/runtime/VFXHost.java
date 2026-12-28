package com.lowdragmc.photon.client.vfx.runtime;

import com.lowdragmc.photon.client.gameobject.IFXObject;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

public interface VFXHost {
    VFXHost NOWHERE = of(null);

    @Nullable
    Level level();

    /** The objects of the same effect: force fields, colliders. */
    default Iterable<? extends IFXObject> objects() {
        return List.of();
    }

    @Nullable
    default Entity owner() {
        return null;
    }

    static VFXHost of(@Nullable Level level) {
        return () -> level;
    }
}
