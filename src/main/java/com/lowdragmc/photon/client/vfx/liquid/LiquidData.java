package com.lowdragmc.photon.client.vfx.liquid;

import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.data.VFXData;
import com.lowdragmc.photon.client.vfx.data.VFXDataContext;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import java.util.Objects;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

/**
 * Has the particles of a system be a liquid: ahead of the update that asks for this, a {@link LiquidGrid} moves them on
 * by a step. The kernel itself needs nothing of it, what it is told is in the attributes.
 */
public record LiquidData(LiquidSettings settings) implements VFXData {

    /** What it is told anew in every step is no difference. */
    @Override
    public boolean isLike(VFXData other) {
        return other instanceof LiquidData(var its) && settings.mixing() > 0 == its.mixing() > 0
                && settings.with(0, 0, 0).equals(its.with(0, 0, 0));
    }

    @Override
    public int preparations() {
        return LiquidGrid.PARTS_BEFORE + LiquidGrid.PARTS_OF_TURN * Mth.ceil(VFXInstance.LONGEST_STEP * settings.turns())
                + (settings.mixing() > 0 ? LiquidGrid.PARTS_AFTER : 0);
    }

    @Override
    public void prepare(int round, VFXDataContext context, CommandList commands) {
        var system = context.system();
        var grid = system.extra(LiquidGrid.class, () -> LiquidGrid.create(system.program(), settings, context.instance()));
        if (round == 0) grid.begin(context, commands);
        grid.go(round);
    }

    @Override
    public String declare(Slots slots) {
        return "";
    }

    @Override
    public void bind(VFXDataContext context, CommandList commands, CommandList.DispatchBuilder kernel, Slots slots) {
    }

    /** What kind of liquid the particles of a system are. Null when they are none. */
    @Nullable
    public static LiquidSettings of(CompiledVFX.ParticleSystem system) {
        return system.passes().stream().flatMap(pass -> pass.kernel().data().stream())
                .map(binding -> binding.data() instanceof LiquidData liquid ? liquid.settings : null).filter(Objects::nonNull).findFirst().orElse(null);
    }
}
