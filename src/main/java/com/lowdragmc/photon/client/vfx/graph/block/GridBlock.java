package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.compiler.GridCells.Border;
import com.lowdragmc.photon.client.vfx.compiler.GridCells;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.GridChoices;
import net.minecraft.network.chat.Component;

/** Something the cells of a grid do with each other, by what they had when the stage began. */
public abstract class GridBlock extends VFXBlock {
    protected abstract void emit(ShaderCompileContext ctx, VFXScope vfx, GridCells grid);

    @Override
    public final void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var grid = GridChoices.find(ctx, vfx, "");
        if (grid == null) return;
        ctx.line("{");
        ctx.line("ivec3 cell = " + vfx.cell() + ";");
        emit(ctx, vfx, grid);
        ctx.line("}");
    }

    protected final Border border() {
        return GridChoices.border(option(GridChoices.BORDER, String.class, GridChoices.EDGE));
    }

    /** Whether something in between two values of it makes sense. An error otherwise. */
    protected static boolean blends(ShaderCompileContext ctx, VFXAttribute attribute) {
        if (attribute.type() != GlslType.INT && attribute.type() != GlslType.BOOL) return true;
        ctx.error(Component.translatable("vfx.error.grid_takes", attribute.name().replaceFirst("^custom_", "")));
        return false;
    }

    /** Stands for {@code readStart} of attributes that share a slot with others. */
    protected static String start(VFXScope vfx, VFXAttribute attribute) {
        return vfx.readStart(attribute) + (attribute.alias() == null ? "" : "." + attribute.alias().swizzle());
    }
}
