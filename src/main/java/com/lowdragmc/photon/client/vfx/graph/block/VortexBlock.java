package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;

/** Drives particles around an axis, and in towards it or out. */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_vortex", group = "vfx_block/vfx_force", graphTypes = VFXGraph.class, priority = 5)
public class VortexBlock extends AbstractForceBlock {
    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, FLOW, FLOWS);
        spaceOption(context);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        vector(context, "center", 0, 0, 0);
        vector(context, "axis", 0, 1, 0);
        number(context, "strength", 1f);
        number(context, "pull", 0f);
        number(context, "radius", 0f);
        number(context, "falloff", 1f);
        flowPorts(context);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var axis = ctx.temp(GlslType.VEC3, "pv_direction(" + vfx.toSimulation(ctx.input("axis"), Meaning.DIRECTION, space()) + ")");
        var arm = ctx.temp(GlslType.VEC3, vfx.read(VFXAttributes.POSITION) + " - "
                + vfx.toSimulation(ctx.input("center"), Meaning.POSITION, space()));
        ctx.line(arm + " -= " + axis + " * dot(" + arm + ", " + axis + ");");
        var distance = ctx.temp(GlslType.FLOAT, "length(" + arm + ")");
        ctx.line(arm + " /= max(" + distance + ", 1e-4);");
        push(ctx, vfx, "(cross(" + axis + ", " + arm + ") * " + ctx.input("strength") + " - " + arm + " * " + ctx.input("pull")
                + ") * " + falloff(ctx, distance.code()));
    }
}
