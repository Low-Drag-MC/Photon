package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;

/** Leaves the direction away from the shape in {@code direction}. */
@UseWithContext({InitializeContext.class, UpdateContext.class})
@NodeAttribute(name = "vfx_position_shape", group = "vfx_block/vfx_position", graphTypes = VFXGraph.class, priority = 10)
public class PositionShapeBlock extends VFXBlock {
    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        ShapePorts.option(context, VFXShapes.ids());
        Sampling.option(this, context);
        choice(context, Composition.OPTION, Composition.ALL);
        spaceOption(context);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        ShapePorts.ports(context, ShapePorts.of(getNodeModel()));
        number(context, "thickness", 1f);
        Sampling.ports(this, context);
        Composition.ports(context, composition());
    }

    private String composition() {
        return option(Composition.OPTION, String.class, Composition.OVERWRITE);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var shape = ShapePorts.read(ctx, vfx, ShapePorts.of(getNodeModel()));
        var numbers = Sampling.numbers(this, ctx, vfx);
        var sample = shape.point(ctx, numbers.code(), "clamp(" + ctx.input("thickness") + ", 0.0, 1.0)");
        Composition.write(ctx, vfx, VFXAttributes.POSITION, composition(), "(" + vfx.toSimulation(
                new ShaderExpr(sample.position(), GlslType.VEC3), Composition.meaning(Meaning.POSITION, composition()), space()) + ")");
        ctx.line(vfx.write(VFXAttributes.DIRECTION) + " = pv_direction(" + vfx.toSimulation(
                new ShaderExpr(sample.away(), GlslType.VEC3), Meaning.DIRECTION, space()) + ");");
    }
}
