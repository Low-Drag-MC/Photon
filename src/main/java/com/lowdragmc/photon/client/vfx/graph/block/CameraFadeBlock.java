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

/** Fades particles out that come too near to the camera, and those far away. */
@UseWithContext(OutputContext.class)
@NodeAttribute(name = "vfx_camera_fade", group = "vfx_block/vfx_output", graphTypes = VFXGraph.class, priority = 9)
public class CameraFadeBlock extends VFXBlock {
    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "nearGone", 0.25f);
        number(context, "nearFull", 1f);
        number(context, "farFull", 0f);
        number(context, "farGone", 0f);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var depth = CameraData.depth(ctx, vfx, vfx.read(VFXAttributes.POSITION));
        var near = ctx.temp(GlslType.VEC2, "vec2(" + ctx.input("nearGone") + ", " + ctx.input("nearFull") + ")");
        var far = ctx.temp(GlslType.VEC2, "vec2(" + ctx.input("farFull") + ", " + ctx.input("farGone") + ")");
        vfx.read(VFXAttributes.ALPHA);
        var alpha = vfx.write(VFXAttributes.ALPHA);
        ctx.line(alpha + " *= clamp((" + depth + " - " + near + ".x) / max(" + near + ".y - " + near + ".x, 1e-5), 0.0, 1.0);");
        ctx.line("if (" + far + ".y > 0.0) " + alpha + " *= clamp((" + far + ".y - " + depth + ") / max(" + far + ".y - " + far
                + ".x, 1e-5), 0.0, 1.0);");
    }
}
