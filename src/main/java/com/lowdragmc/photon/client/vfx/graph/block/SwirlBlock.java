package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.GridCells.Change;
import com.lowdragmc.photon.client.vfx.compiler.GridCells;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.GridChoices;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;

/** Gives eddies back what the flow loses to the coarseness of the cells (vorticity confinement). */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_swirl", group = "vfx_block/vfx_grid", graphTypes = VFXGraph.class, priority = 7)
public class SwirlBlock extends GridBlock {
    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, GridChoices.BORDER, GridChoices.BORDERS);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "strength", 2f);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx, GridCells grid) {
        ctx.line("vec3 rise = vec3(0.0);");
        ctx.line("float edge = 0.0;");
        for (int axis = 0; axis < 3; axis++) {
            if (!grid.shape().spans(axis)) continue;
            ctx.line("{");
            ctx.line("ivec3 step = ivec3(0);");
            ctx.line("step[" + axis + "] = 1;");
            ctx.line("rise[" + axis + "] = (length(" + curl(grid, "cell + step") + ") - length(" + curl(grid, "cell - step") + ")) / PV_CELL[" + axis + "];");
            ctx.line("edge = max(edge, PV_CELL[" + axis + "]);");
            ctx.line("}");
        }
        ctx.line("float steep = length(rise);");
        var before = vfx.read(VFXAttributes.VELOCITY);
        ctx.line("if (steep > 1e-5) " + vfx.write(VFXAttributes.VELOCITY) + " = " + before + " + cross(rise / steep, " + curl(grid, "cell") + ") * (edge * "
                + ctx.input("strength") + " * " + vfx.deltaTime() + ");");
    }

    private ShaderExpr curl(GridCells grid, String cell) {
        return grid.change(Change.CURL, VFXAttributes.VELOCITY, new ShaderExpr(cell, GlslType.IVEC3), border());
    }
}
