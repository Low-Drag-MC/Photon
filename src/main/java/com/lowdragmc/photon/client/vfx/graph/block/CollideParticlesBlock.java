package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.NeighborData;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;

/**
 * Keeps particles of a system from overlapping, each a ball as large as it is drawn. In a stage of its own that runs a
 * few times a pile of them settles.
 */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_collide_particles", group = "vfx_block/vfx_collision", graphTypes = VFXGraph.class, priority = 14)
public class CollideParticlesBlock extends VFXBlock {
    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "bounce", 0.3f);
        number(context, "strength", 1f);
        context.addInputPort("most", TypeHandles.INT).withDefaultValue(16);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var data = new NeighborData(0);
        vfx.use(data);
        // what the others are to it has to be kept as well
        var velocity = vfx.read(VFXAttributes.VELOCITY);
        ctx.line("{");
        ctx.line("PD_Push push = pd_" + data.name() + "Push(" + vfx.readStart(VFXAttributes.POSITION) + ", " + velocity + ", 0.5 * "
                + vfx.read(VFXAttributes.SIZE) + ", " + vfx.read(VFXAttributes.MASS) + ", " + ctx.input("bounce") + ", pv_n, max("
                + ctx.input("most") + ", 1));");
        ctx.line("if (push.count > 0) {");
        ctx.line(vfx.write(VFXAttributes.POSITION) + " += push.move * " + ctx.input("strength") + ";");
        ctx.line(vfx.write(VFXAttributes.VELOCITY) + " += push.kick;");
        ctx.line(vfx.writeStart(VFXAttributes.VELOCITY) + " += push.kick;");
        vfx.read(VFXAttributes.COLLISIONS);
        ctx.line(vfx.write(VFXAttributes.COLLISIONS) + "++;");
        ctx.line(vfx.write(VFXAttributes.COLLIDED) + " = true;");
        ctx.line("}");
        ctx.line("}");
    }
}
