package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.photon.client.vfx.compiler.GridCells.Border;
import com.lowdragmc.photon.client.vfx.compiler.GridCells;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.compiler.VFXStage;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** What the nodes that look into grids have in common. */
public final class GridChoices {
    public static final String BORDER = "border";
    public static final String EDGE = "Edge";
    public static final String REPEAT = "Repeat";
    public static final String NOTHING = "Nothing";
    public static final List<String> BORDERS = List.of(EDGE, REPEAT, NOTHING);

    public static final String FILTER = "filter";
    public static final String SMOOTH = "Smooth";
    public static final String SHARP = "Sharp";
    public static final String NEAREST = "Nearest";
    public static final List<String> FILTERS = List.of(SMOOTH, SHARP, NEAREST);

    private GridChoices() {
    }

    public static Border border(String choice) {
        return choice.equals(REPEAT) ? Border.REPEAT : choice.equals(NOTHING) ? Border.NOTHING : Border.CLAMP;
    }

    /** The grid of that name, without one the grid the node is in. Null with an error on the node when there is none. */
    @Nullable
    public static GridCells find(ShaderCompileContext ctx, VFXScope vfx, String system) {
        if (system.isEmpty() && vfx.grid() == null) {
            ctx.error(Component.translatable("vfx.error.no_grid"));
            return null;
        }
        var particles = system.isEmpty() ? vfx.own() : vfx.other(system);
        if (particles == null || particles.grid() == null) {
            ctx.error(Component.translatable(particles == null ? "vfx.error.no_system" : "vfx.error.no_grid"));
            return null;
        }
        if (vfx.stage() == VFXStage.INITIALIZE && vfx.grid() != null && particles == vfx.own()) {
            ctx.error(Component.translatable("vfx.error.grid_early"));
            return null;
        }
        return particles.grid();
    }
}
