package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import org.joml.Vector3f;

/** Accelerates everything alike, whatever its mass. Down is the world's down. */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_gravity", group = "vfx_block/vfx_force", graphTypes = VFXGraph.class, priority = 10)
public class GravityBlock extends VFXBlock {
    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        context.addInputPort("force", RenderTypeGraphTypes.VEC3).withDefaultValue(new Vector3f(0, -9.81f, 0));
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var pull = vfx.toSimulation(ctx.input("force"), VFXAttribute.Meaning.DIRECTION, VFXSpace.WORLD);
        vfx.read(VFXAttributes.VELOCITY);
        ctx.line(vfx.write(VFXAttributes.VELOCITY) + " += " + pull + " * " + vfx.deltaTime() + ";");
    }
}
