package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;

/** Slows particles down: the share of its velocity one loses in a second, for a mass of one. */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_drag", group = "vfx_block/vfx_force", graphTypes = VFXGraph.class, priority = 8)
public class DragBlock extends AbstractForceBlock {
    private static final String BY_SIZE = "bySize";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        flag(context, BY_SIZE, false);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "drag", 1f);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var drag = "max(" + ctx.input("drag") + ", 0.0)";
        if (option(BY_SIZE, Boolean.class, false)) {
            var size = ctx.temp(GlslType.VEC2, vfx.read(VFXAttributes.SIZE) + " * " + vfx.read(VFXAttributes.SCALE) + ".xy");
            drag += " * abs(" + size + ".x * " + size + ".y)";
        }
        vfx.read(VFXAttributes.VELOCITY);
        ctx.line(vfx.write(VFXAttributes.VELOCITY) + " *= exp(-" + drag + " * " + vfx.deltaTime() + " / " + mass(vfx) + ");");
    }
}
