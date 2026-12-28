package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.ForceFieldData;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;

/** What the force fields of the effect do to particles, as on a particle emitter whose External Forces are on. */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_force_fields", group = "vfx_block/vfx_force", graphTypes = VFXGraph.class, priority = 2)
public class ForceFieldsBlock extends VFXBlock {
    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "multiplier", 1f);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        vfx.use(ForceFieldData.INSTANCE);
        var life = vfx.isWritten(VFXAttributes.LIFETIME)
                ? vfx.read(VFXAttributes.AGE) + " / max(" + vfx.read(VFXAttributes.LIFETIME) + ", 1e-6)" : "0.0";
        var velocity = new ShaderExpr("pd_applyFields(" + vfx.simulationToWorld(vfx.read(VFXAttributes.POSITION), Meaning.POSITION) + ", "
                + vfx.simulationToWorld(vfx.read(VFXAttributes.VELOCITY), Meaning.DIRECTION) + ", " + vfx.read(VFXAttributes.SIZE) + ", "
                + life + ", " + vfx.deltaTime() + ", " + ctx.input("multiplier") + ")", GlslType.VEC3);
        // needs a name of its own: the matrix of a local system comes in front of it
        var world = ctx.temp(GlslType.VEC3, velocity.code());
        ctx.line(vfx.write(VFXAttributes.VELOCITY) + " = " + vfx.worldToSimulation(world, Meaning.DIRECTION) + ";");
    }
}
