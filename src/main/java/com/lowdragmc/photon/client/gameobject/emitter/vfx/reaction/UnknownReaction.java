package com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction;

import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.vfx.runtime.VFXEvent;
import lombok.RequiredArgsConstructor;
import net.minecraft.nbt.CompoundTag;

/** Stands in for one of a mod that is not there, and is saved as that. */
@RequiredArgsConstructor
final class UnknownReaction implements IVFXReaction {
    private final CompoundTag saved;

    @Override
    public void react(VFXEmitter emitter, VFXEvent event) {
    }

    @Override
    public String name() {
        return saved.getString("type");
    }

    @Override
    public CompoundTag save() {
        return saved.copy();
    }
}
