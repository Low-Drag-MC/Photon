package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.world.BlockData;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;

/** Whether a place is inside a block or a fluid. */
@NodeAttribute(name = "vfx_block_at", group = "vfx_operator/vfx_world", graphTypes = VFXGraph.class, priority = 6)
public class BlockAtNode extends VFXOperator {
    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        spaceOption(context, SPACE);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        place(context, "position");
        context.addOutputPort("solid", TypeHandles.BOOL);
        context.addOutputPort("water", TypeHandles.BOOL);
        context.addOutputPort("lava", TypeHandles.BOOL);
        context.addOutputPort("fluid", TypeHandles.BOOL);
        context.addOutputPort("depth", TypeHandles.FLOAT);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        vfx.use(BlockData.INSTANCE);
        var at = world(ctx, vfx, "position", space(SPACE));
        var depth = ctx.temp(GlslType.FLOAT, "0.0");
        ctx.output("solid", ctx.temp(GlslType.BOOL, "pd_insideBlock(" + at + ")"));
        var kind = ctx.temp(GlslType.INT, "pd_insideFluid(" + at + ", " + depth + ")");
        ctx.line("pd_blocksRequest();");
        ctx.output("water", new ShaderExpr("(" + kind + " == 1)", GlslType.BOOL));
        ctx.output("lava", new ShaderExpr("(" + kind + " == 2)", GlslType.BOOL));
        ctx.output("fluid", new ShaderExpr("(" + kind + " != 0)", GlslType.BOOL));
        ctx.output("depth", depth);
    }
}
