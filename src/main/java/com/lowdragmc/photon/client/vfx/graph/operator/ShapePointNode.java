package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;

/** The place on a shape that three numbers in 0..1 stand for: along it, across it, and in from the middle to the surface. */
@NodeAttribute(name = "vfx_shape_point", group = "vfx_operator/vfx_shapes", graphTypes = VFXGraph.class, priority = 9)
public class ShapePointNode extends VFXOperator {
    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        ShapePorts.option(context, VFXShapes.ids());
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        vector(context, "numbers", 0, 0.5f, 1);
        number(context, "thickness", 1f);
        ShapePorts.ports(context, ShapePorts.of(getNodeModel()));
        context.addOutputPort("position", RenderTypeGraphTypes.VEC3);
        context.addOutputPort("away", RenderTypeGraphTypes.VEC3);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var shape = ShapePorts.read(ctx, vfx, ShapePorts.of(getNodeModel()));
        var sample = shape.point(ctx, ctx.input("numbers").code(), "clamp(" + ctx.input("thickness") + ", 0.0, 1.0)");
        ctx.output("position", new ShaderExpr(sample.position(), GlslType.VEC3));
        ctx.output("away", new ShaderExpr(sample.away(), GlslType.VEC3));
    }
}
