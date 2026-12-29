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

@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_limit_speed", group = "vfx_block/vfx_velocity", graphTypes = VFXGraph.class, priority = 8)
public class LimitSpeedBlock extends VFXBlock {
    /** For what never stands still: one that is slower than some speed picks up. */
    public static final String KEEPS_MOVING = "keepsMoving";

    private boolean keepsMoving() {
        return option(KEEPS_MOVING, Boolean.class, false);
    }

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        flag(context, KEEPS_MOVING, false);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "limit", 1f);
        if (keepsMoving()) number(context, "least", 0.5f);
        number(context, "damping", 1f);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var velocity = vfx.read(VFXAttributes.VELOCITY);
        var speed = ctx.temp(GlslType.FLOAT, "length(" + velocity + ")");
        var limit = ctx.temp(GlslType.FLOAT, "max(" + ctx.input("limit") + ", 0.0)");
        var damping = ctx.temp(GlslType.FLOAT, "clamp(" + ctx.input("damping") + ", 0.0, 1.0)");
        // the same whatever the length of a step
        var kept = "pow(1.0 - " + damping + ", " + vfx.deltaTime() + ")";
        ctx.line("if (" + speed + " > " + limit + ") " + vfx.write(VFXAttributes.VELOCITY) + " *= (" + damping
                + " >= 1.0 ? " + limit + " : mix(" + limit + ", " + speed + ", " + kept + ")) / " + speed + ";");
        if (!keepsMoving()) return;
        var least = ctx.temp(GlslType.FLOAT, "min(max(" + ctx.input("least") + ", 0.0), " + limit + ")");
        ctx.line("if (" + speed + " < " + least + " && " + speed + " > 1e-6) " + vfx.write(VFXAttributes.VELOCITY) + " *= (" + damping
                + " >= 1.0 ? " + least + " : mix(" + least + ", " + speed + ", " + kept + ")) / " + speed + ";");
    }
}
