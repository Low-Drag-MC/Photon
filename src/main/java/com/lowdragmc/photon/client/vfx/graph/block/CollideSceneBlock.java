package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.SceneData;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;

/** Lets particles bounce off what is seen on the screen: everything solid, but nothing that is hidden or behind the camera. */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_collide_scene", group = "vfx_block/vfx_collision", graphTypes = VFXGraph.class, priority = 19)
public class CollideSceneBlock extends VFXBlock {
    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        Contact.options(this, context);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "thickness", 1f);
        Contact.ports(this, context);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        vfx.use(SceneData.INSTANCE);
        var thickness = ctx.temp(GlslType.FLOAT, "max(" + ctx.input("thickness") + ", 0.0)");
        Contact.sweep(this, ctx, vfx, (from, to, radius, rest) -> ctx.line("hit = pd_sweepScene(" + from + ", " + to + ", " + radius + ", " + thickness + ");"));
    }
}
