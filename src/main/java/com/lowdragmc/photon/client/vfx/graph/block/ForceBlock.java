package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;

/** A push the same everywhere, or a wind that carries particles along. Heavier ones give in less. */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_force", group = "vfx_block/vfx_force", graphTypes = VFXGraph.class, priority = 9)
public class ForceBlock extends AbstractForceBlock {
    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, FLOW, FLOWS);
        spaceOption(context);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        vector(context, "force", 1, 0, 0);
        flowPorts(context);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        push(ctx, vfx, vfx.toSimulation(ctx.input("force"), Meaning.DIRECTION, space()).code());
    }
}
