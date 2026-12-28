package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;

/** How far a place is from a shape, below zero inside, and the direction away from it. */
@NodeAttribute(name = "vfx_shape_distance", group = "vfx_operator/vfx_shapes", graphTypes = VFXGraph.class, priority = 10)
public class ShapeDistanceNode extends VFXOperator {
    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        ShapePorts.option(context, VFXShapes.ids());
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        place(context, "position");
        ShapePorts.ports(context, ShapePorts.of(getNodeModel()));
        context.addOutputPort("distance", TypeHandles.FLOAT);
        context.addOutputPort("away", RenderTypeGraphTypes.VEC3);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var shape = ShapePorts.read(ctx, vfx, ShapePorts.of(getNodeModel()));
        var local = ctx.temp(GlslType.VEC3, shape.inside(own(ctx, vfx, "position", VFXSpace.LOCAL).code()));
        ctx.output("distance", new ShaderExpr(shape.distance(local.code()), GlslType.FLOAT));
        ctx.output("away", new ShaderExpr(shape.outside(shape.slope(ctx, local.code())), GlslType.VEC3));
    }
}
