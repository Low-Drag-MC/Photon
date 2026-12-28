package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.graph.operator.NeighborsNode;

/** Has particles keep together the way birds do: not too close, in one direction, near the others. */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_flock", group = "vfx_block/vfx_force", graphTypes = VFXGraph.class, priority = 2)
public class FlockBlock extends AbstractForceBlock {
    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "radius", 1f);
        number(context, "separation", 4f);
        number(context, "alignment", 2f);
        number(context, "cohesion", 1f);
        context.addInputPort("most", TypeHandles.INT).withDefaultValue(32);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var data = NeighborsNode.data(ctx, "radius");
        vfx.use(data);
        var position = vfx.readStart(VFXAttributes.POSITION);
        var velocity = vfx.read(VFXAttributes.VELOCITY);
        ctx.line("{");
        ctx.line("PD_Crowd crowd = pd_" + data.name() + "Around(" + position + ", " + ctx.input("radius") + ", pv_n, max(" + ctx.input("most") + ", 1));");
        ctx.line("if (crowd.count > 0) {");
        ctx.line(vfx.write(VFXAttributes.VELOCITY) + " += (crowd.away / float(crowd.count) * " + ctx.input("separation") + " + (crowd.velocities / float(crowd.count) - "
                + velocity + ") * " + ctx.input("alignment") + " + (crowd.positions / float(crowd.count) - " + position + ") * " + ctx.input("cohesion")
                + ") * (" + vfx.deltaTime() + " / " + mass(vfx) + ");");
        ctx.line("}");
        ctx.line("}");
    }
}
