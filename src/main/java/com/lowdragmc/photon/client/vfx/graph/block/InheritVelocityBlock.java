package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.SystemValue;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;

/** Adds some of the velocity the playing object has. */
@UseWithContext({InitializeContext.class, UpdateContext.class})
@NodeAttribute(name = "vfx_inherit_velocity", group = "vfx_block/vfx_velocity", graphTypes = VFXGraph.class, priority = 9)
public class InheritVelocityBlock extends VFXBlock {
    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "amount", 1f);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var velocity = vfx.toSimulation(vfx.system(SystemValue.OBJECT_VELOCITY), Meaning.DIRECTION, VFXSpace.WORLD);
        var amount = ctx.input("amount");
        vfx.read(VFXAttributes.VELOCITY);
        ctx.line(vfx.write(VFXAttributes.VELOCITY) + " += " + velocity + " * " + amount + ";");
    }
}
