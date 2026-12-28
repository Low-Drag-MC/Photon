package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;

/** Pulls particles to a point, or away from it when the strength is negative. */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_attract", group = "vfx_block/vfx_force", graphTypes = VFXGraph.class, priority = 6)
public class AttractBlock extends AbstractForceBlock {
    private static final String KILL = "kill";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        flag(context, KILL, false);
        spaceOption(context);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        vector(context, "center", 0, 0, 0);
        number(context, "strength", 1f);
        // as far as it reaches; 0 for everywhere
        number(context, "radius", 0f);
        number(context, "falloff", 1f);
        if (option(KILL, Boolean.class, false)) number(context, "killRadius", 0.1f);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var way = ctx.temp(GlslType.VEC3, vfx.toSimulation(ctx.input("center"), Meaning.POSITION, space()) + " - "
                + vfx.read(VFXAttributes.POSITION));
        var distance = ctx.temp(GlslType.FLOAT, "length(" + way + ")");
        var reach = falloff(ctx, distance.code());
        push(ctx, vfx, way + " / max(" + distance + ", 1e-4) * " + ctx.input("strength") + " * " + reach);
        if (option(KILL, Boolean.class, false)) {
            ctx.line("if (" + distance + " < " + ctx.input("killRadius") + ") {");
            vfx.kill();
            ctx.line("}");
        }
    }
}
