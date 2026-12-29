package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.GridCells.Border;
import com.lowdragmc.photon.client.vfx.compiler.GridCells;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import java.util.List;

/** The surface of water: heights that pull on each other, and carry on by themselves. */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_waves", group = "vfx_block/vfx_grid", graphTypes = VFXGraph.class, priority = 5)
public class WavesBlock extends GridBlock {
    public static final String BORDERS = "borders";
    public static final String REFLECT = "Reflect";
    public static final String FADE = "Fade Out";
    public static final String REPEAT = "Repeat";
    public static final VFXAttribute HEIGHT = VFXAttribute.custom("height", GlslType.FLOAT);
    /** How fast the height changes, in blocks a second. */
    public static final VFXAttribute RISE = VFXAttribute.custom("rise", GlslType.FLOAT);

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, BORDERS, List.of(REFLECT, FADE, REPEAT));
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "speed", 2f);
        number(context, "damping", 0.5f);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx, GridCells grid) {
        var borders = option(BORDERS, String.class, REFLECT);
        var border = borders.equals(REPEAT) ? Border.REPEAT : Border.CLAMP;
        var here = vfx.readStart(HEIGHT);
        ctx.line("float pull = 0.0, rough = 0.0, fine = 0.0, shore = 1e9;");
        for (int axis = 0; axis < 3; axis++) {
            if (!grid.shape().spans(axis)) continue;
            var step = "ivec3(" + (axis == 0 ? 1 : 0) + ", " + (axis == 1 ? 1 : 0) + ", " + (axis == 2 ? 1 : 0) + ")";
            ctx.line("pull += (" + grid.in(HEIGHT, new ShaderExpr("cell + " + step, GlslType.IVEC3), border) + " + "
                    + grid.in(HEIGHT, new ShaderExpr("cell - " + step, GlslType.IVEC3), border) + " - 2.0 * " + here + ") / (PV_CELL[" + axis + "] * PV_CELL[" + axis + "]);");
            ctx.line("rough += (" + rise(grid, "cell + 2 * " + step, border) + " + " + rise(grid, "cell - 2 * " + step, border) + " - 4.0 * ("
                    + rise(grid, "cell + " + step, border) + " + " + rise(grid, "cell - " + step, border) + ") + 6.0 * " + vfx.readStart(RISE) + ") / (PV_CELL[" + axis + "] * PV_CELL[" + axis + "]);");
            ctx.line("fine += 1.0 / (PV_CELL[" + axis + "] * PV_CELL[" + axis + "]);");
            ctx.line("shore = min(shore, float(min(cell[" + axis + "], PV_CELLS[" + axis + "] - 1 - cell[" + axis + "])) / float(PV_CELLS[" + axis + "]));");
        }
        // much farther than half a cell a step and they would grow out of nothing. They get less time then instead of being
        // slower: a pull that changes with every frame would feed them
        ctx.line("float speed = abs(" + ctx.input("speed") + "), lasts = min(" + vfx.deltaTime() + ", 0.65 / (sqrt(fine) * max(speed, 1e-5)));");
        ctx.line("float calm = max(" + ctx.input("damping") + ", 0.0) * " + vfx.deltaTime() + (borders.equals(FADE) ? " + 12.0 * speed * sqrt(fine) * pow(max(1.0 - shore * 8.0, 0.0), 2.0) * 0.1 * lasts" : "") + ";");
        var rise = vfx.read(RISE);
        // steps of uneven lengths feed waves of a few cells, the more the longer they are for them: those are taken out as much
        ctx.line(vfx.write(RISE) + " = (" + rise + " + speed * speed * lasts * (pull - rough * lasts / 16.0)) * exp(-calm);");
        var height = vfx.read(HEIGHT);
        ctx.line(vfx.write(HEIGHT) + " = " + height + " + " + vfx.read(RISE) + " * lasts;");
        ctx.line(vfx.write(Water.LEVEL) + " = " + vfx.read(VFXAttributes.POSITION) + ".y + " + vfx.read(HEIGHT) + ";");
    }

    private static ShaderExpr rise(GridCells grid, String cell, Border border) {
        return grid.in(RISE, new ShaderExpr(cell, GlslType.IVEC3), border);
    }
}
