package com.lowdragmc.photon.core.mixins.accessor;

import net.minecraft.world.entity.WalkAnimationState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(WalkAnimationState.class)
public interface WalkAnimationStateAccessor {
    @Accessor("speedOld")
    void photon$setSpeedOld(float speed);

    @Accessor("position")
    void photon$setPosition(float position);
}
