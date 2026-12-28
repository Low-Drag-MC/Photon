package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;

/** Makes a particle longer the faster it goes. Together with an orientation along the velocity, streaks. */
@UseWithContext(OutputContext.class)
@NodeAttribute(name = "vfx_stretch", group = "vfx_block/vfx_orientation", graphTypes = VFXGraph.class, priority = 9)
public class StretchBlock extends VFXBlock {
    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "bySpeed", 0.1f);
        number(context, "most", 10f);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        vfx.read(VFXAttributes.SCALE);
        ctx.line(vfx.write(VFXAttributes.SCALE) + ".y *= min(1.0 + length(" + vfx.read(VFXAttributes.VELOCITY) + ") * "
                + ctx.input("bySpeed") + ", " + ctx.input("most") + ");");
    }
}
