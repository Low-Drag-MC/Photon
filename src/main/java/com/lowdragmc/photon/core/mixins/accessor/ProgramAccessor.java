package com.lowdragmc.photon.core.mixins.accessor;

import com.mojang.blaze3d.shaders.Program;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Program.class)
public interface ProgramAccessor {
    @Invoker("getId")
    int photon$id();
}
