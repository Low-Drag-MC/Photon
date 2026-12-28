package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;

@UseWithContext(OutputContext.class)
@NodeAttribute(name = "vfx_stretch", group = "vfx_block/vfx_orientation", graphTypes = VFXGraph.class, priority = 9)
public class StretchBlock extends VFXBlock {
    public static final String ALONG_VELOCITY = "alongVelocity";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        flag(context, ALONG_VELOCITY, true);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "bySpeed", 0.1f);
        number(context, "most", 10f);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        if (option(ALONG_VELOCITY, Boolean.class, true)) ctx.line(vfx.write(VFXAttributes.ORIENTATION) + " = " + OrientBlock.alongVelocity(vfx) + ";");
        vfx.read(VFXAttributes.SCALE);
        ctx.line(vfx.write(VFXAttributes.SCALE) + ".y *= min(1.0 + length(" + vfx.read(VFXAttributes.VELOCITY) + ") * "
                + ctx.input("bySpeed") + ", " + ctx.input("most") + ");");
    }
}
