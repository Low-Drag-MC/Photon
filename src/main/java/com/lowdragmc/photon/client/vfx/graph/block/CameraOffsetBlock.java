package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.CameraData;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;

/** Moves a particle towards the camera, to draw it in front of what it is stuck in. */
@UseWithContext(OutputContext.class)
@NodeAttribute(name = "vfx_camera_offset", group = "vfx_block/vfx_output", graphTypes = VFXGraph.class, priority = 8)
public class CameraOffsetBlock extends VFXBlock {
    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "offset", 0.25f);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var way = ctx.temp(GlslType.VEC3, CameraData.position(vfx) + " - " + vfx.read(VFXAttributes.POSITION));
        // never past it
        ctx.line(vfx.write(VFXAttributes.POSITION) + " += pv_direction(" + way + ") * min(" + ctx.input("offset")
                + ", 0.9 * length(" + way + "));");
    }
}
