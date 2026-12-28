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
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;

/** Draws particles to the surface of a shape and holds them there. */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_conform", group = "vfx_block/vfx_force", graphTypes = VFXGraph.class, priority = 4)
public class ConformBlock extends AbstractForceBlock {
    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        ShapePorts.option(context, VFXShapes.ids());
        spaceOption(context);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        ShapePorts.ports(context, ShapePorts.of(getNodeModel()));
        number(context, "speed", 5f);
        number(context, "force", 20f);
        number(context, "stickDistance", 0.1f);
        number(context, "stickForce", 50f);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var shape = ShapePorts.read(ctx, vfx, ShapePorts.of(getNodeModel()));
        var local = ctx.temp(GlslType.VEC3, shape.inside(vfx.fromSimulation(vfx.read(VFXAttributes.POSITION),
                Meaning.POSITION, space()).code()));
        var distance = ctx.temp(GlslType.FLOAT, shape.distance(local.code()) + scale(vfx));
        var away = ctx.temp(GlslType.VEC3, "pv_direction(" + vfx.toSimulation(new ShaderExpr(
                shape.outside(shape.slope(ctx, local.code())), GlslType.VEC3), Meaning.DIRECTION, space()) + ")");
        // near the surface the wanted speed goes to nothing, and what keeps it there takes over
        var near = ctx.temp(GlslType.FLOAT, "smoothstep(0.0, 2.0 * max(" + ctx.input("stickDistance") + ", 1e-5), abs(" + distance + "))");
        var wanted = "-sign(" + distance + ") * " + ctx.input("speed") + " * " + near;
        var change = ctx.temp(GlslType.FLOAT, wanted + " - dot(" + vfx.read(VFXAttributes.VELOCITY) + ", " + away + ")");
        var most = ctx.temp(GlslType.FLOAT, "mix(" + ctx.input("stickForce") + ", " + ctx.input("force") + ", " + near + ") * "
                + vfx.deltaTime() + " / " + mass(vfx));
        ctx.line(vfx.write(VFXAttributes.VELOCITY) + " += " + away + " * clamp(" + change + ", -" + most + ", " + most + ");");
    }
}
