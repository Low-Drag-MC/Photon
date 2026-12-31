package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;

@UseWithContext({InitializeContext.class, UpdateContext.class})
@NodeAttribute(name = "vfx_kill_shape", group = "vfx_block/vfx_collision", graphTypes = VFXGraph.class, priority = 5)
public class KillShapeBlock extends VFXBlock {
    private static final String OUTSIDE = "outside";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        ShapePorts.option(context, ShapePorts.enclosing());
        flag(context, OUTSIDE, false);
        spaceOption(context);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        ShapePorts.ports(context, ShapePorts.of(getNodeModel()));
    }

    @Override
    public boolean mayEnd() {
        return true;
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var shape = ShapePorts.read(ctx, vfx, ShapePorts.of(getNodeModel()), space());
        var local = shape.inside(vfx.fromSimulation(vfx.read(VFXAttributes.POSITION), Meaning.POSITION, space()).code());
        ctx.line("if (" + shape.distance(local) + (option(OUTSIDE, Boolean.class, false) ? " > " : " < ") + "0.0) {");
        vfx.kill();
        ctx.line("}");
    }
}
