package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.SystemValue;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;

/** Swirls particles about with noise that has no sources or sinks, so they never bunch up. */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_turbulence", group = "vfx_block/vfx_force", graphTypes = VFXGraph.class, priority = 7)
public class TurbulenceBlock extends AbstractForceBlock {
    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, FLOW, FLOWS);
        spaceOption(context);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "strength", 1f);
        number(context, "frequency", 1f);
        context.addInputPort("octaves", TypeHandles.INT).withDefaultValue(1);
        number(context, "roughness", 0.5f);
        number(context, "lacunarity", 2f);
        number(context, "evolution", 0.5f);
        flowPorts(context);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        vfx.include("photon:vfx/noise.glsl");
        var at = vfx.fromSimulation(vfx.read(VFXAttributes.POSITION), Meaning.POSITION, space());
        var swirl = new ShaderExpr("pv_curlNoise(" + at + " * " + ctx.input("frequency") + ", " + ctx.input("octaves") + ", "
                + ctx.input("lacunarity") + ", " + ctx.input("roughness") + ", " + vfx.system(SystemValue.TIME) + " * "
                + ctx.input("evolution") + ")", GlslType.VEC3);
        push(ctx, vfx, vfx.toSimulation(swirl, Meaning.DIRECTION, space()) + " * " + ctx.input("strength"));
    }
}
