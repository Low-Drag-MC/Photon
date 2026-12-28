package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.compiler.VFXStage;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import net.minecraft.network.chat.Component;

@NodeAttribute(name = "vfx_cell", group = "vfx_operator/vfx_grid", graphTypes = VFXGraph.class, priority = 4)
public class CellNode extends VFXOperator {
    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        context.addOutputPort("cell", RenderTypeGraphTypes.VEC3);
        context.addOutputPort("fraction", RenderTypeGraphTypes.VEC3);
        context.addOutputPort("number", TypeHandles.INT);
        context.addOutputPort("cells", RenderTypeGraphTypes.VEC3);
        context.addOutputPort("cellSize", RenderTypeGraphTypes.VEC3);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        boolean known = vfx.grid() != null && vfx.stage() != VFXStage.SPAWN;
        if (!known) ctx.error(Component.translatable("vfx.error.no_grid"));
        output(ctx, known, "cell", GlslType.VEC3, "vec3(" + vfx.cell() + ")");
        output(ctx, known, "fraction", GlslType.VEC3, "((vec3(" + vfx.cell() + ") + 0.5) / vec3(PV_CELLS))");
        output(ctx, known, "number", GlslType.INT, "int(pv_slot)");
        output(ctx, known, "cells", GlslType.VEC3, "vec3(PV_CELLS)");
        output(ctx, known, "cellSize", GlslType.VEC3, "PV_CELL");
    }

    private static void output(ShaderCompileContext ctx, boolean known, String port, GlslType type, String value) {
        ctx.output(port, known ? new ShaderExpr(value, type) : ctx.unavailable(type));
    }
}
