package com.lowdragmc.photon.client.vfx.smoke;

import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.gpu.GpuVolume.Format;
import com.lowdragmc.photon.client.gpu.GpuVolume;
import com.lowdragmc.photon.client.vfx.compiler.SmokeGlsl;
import java.util.List;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

/**
 * The spaces that particles fill with the gas of a {@link SmokeGrid}, each out from where its particle is, round every
 * corner and never through a wall. For every two cells along each axis there is how much is left of the way the gas can
 * go when it gets there. That way grows until as many cells are in reach as the volume of the space takes.
 */
final class SmokeSpaces {
    /** By how many cells they grow in a usual step. */
    private static final int ROUNDS = 6;
    private static final int SPACES = SmokeGlsl.SPLATS + 2, TEXTURES = GpuDevice.FIRST_TEXTURE_SLOT;

    private final SmokeGrid grid;
    private final SmokeKernels.Spaces kernels;
    private final GpuBuffer spaces;
    private GpuVolume reach, next;
    private GpuVolume holes, nextHoles;
    private final GpuVolume filled;

    SmokeSpaces(SmokeGrid grid, GpuDevice device, SmokeKernels.Spaces kernels) {
        this.grid = grid;
        this.kernels = kernels;
        spaces = grid.own(device.createBuffer("vfx smoke spaces", SmokeGlsl.spaceBytes()));
        reach = grid.volume(device, "reach", Format.RG16F, 2);
        next = grid.volume(device, "next reach", Format.RG16F, 2);
        filled = grid.volume(device, "filled", Format.RGBA16F, 2);
        holes = grid.volume(device, "holes", Format.R16F, 2);
        nextHoles = grid.volume(device, "next holes", Format.R16F, 2);
    }

    /**
     * @param added  heat, and how fast what is there is taken away
     * @param before of the grid this one goes on with
     */
    void record(List<Runnable> parts, CommandList commands, CommandList.UniformRange step, GpuBuffer splats, GpuVolume solid, GpuVolume added,
                @Nullable SmokeSpaces before, float seconds) {
        if (before != null) parts.add(() -> commands.copy(before.spaces.all(), spaces.all()));
        parts.add(() -> grid.planned(commands, kernels.plan(), step).storage(SmokeGlsl.SPLATS + 1, splats.all(), GpuAccess.READ)
                .storage(SPACES, spaces.all(), GpuAccess.READ_WRITE).dispatch(1));
        int rounds = Mth.clamp(Mth.ceil(seconds * 60 * ROUNDS), 4, 4 * ROUNDS);
        for (int i = 0; i < rounds; i++) {
            var from = reach;
            var to = next;
            reach = to;
            next = from;
            var spread = i == 0 ? kernels.begin() : kernels.spread();
            parts.add(() -> grid.planned(commands, spread, step).storage(SPACES, spaces.all(), GpuAccess.READ).volume(TEXTURES, from, false)
                    .volume(TEXTURES + 1, solid, false).image(0, to, GpuAccess.WRITE).dispatchIndirect(grid.groups(1)));
        }
        var now = reach;
        GpuVolume old = holes, holes = nextHoles;
        this.holes = holes;
        nextHoles = old;
        parts.add(() -> grid.planned(commands, kernels.fill(), step).storage(SPACES, spaces.all(), GpuAccess.READ_WRITE).volume(TEXTURES, now, false)
                .volume(TEXTURES + 1, solid, false).volume(TEXTURES + 2, added, false).volume(TEXTURES + 3, old, true)
                .image(0, filled, GpuAccess.WRITE).image(1, holes, GpuAccess.WRITE).dispatchIndirect(grid.groups(1)));
    }

    /** For the kernel that has the gas get to what it is to be. */
    void bind(CommandList.DispatchBuilder force) {
        force.storage(SPACES, spaces.all(), GpuAccess.READ).volume(TEXTURES + 9, filled, false);
    }

    GpuVolume filled() {
        return filled;
    }
}
