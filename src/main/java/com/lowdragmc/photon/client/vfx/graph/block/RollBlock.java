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
import java.util.List;

/** Rolls round bodies over the ground without slipping. In the air they go on turning as they did. */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_roll", group = "vfx_block/vfx_orientation", graphTypes = VFXGraph.class, priority = 7)
public class RollBlock extends VFXBlock {
    public static final String ON = "on";
    public static final String TOUCHED = "What It Touches";
    public static final String LEVEL = "A Level";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, ON, List.of(TOUCHED, LEVEL));
        Contact.radiusOption(this, context);
        if (isLevel()) spaceOption(context);
    }

    private boolean isLevel() {
        return option(ON, String.class, TOUCHED).equals(LEVEL);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        if (isLevel()) vector(context, "up", 0, 1, 0);
        Contact.radiusPort(this, context);
    }

    @Override
    public boolean isLast() {
        return true;
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        vfx.include("photon:vfx/turn.glsl");
        onceForLiving(ctx, vfx, () -> {
            var normal = isLevel() ? vfx.toSimulation(ctx.input("up"), Meaning.DIRECTION, space()) : vfx.read(VFXAttributes.DIRECTION);
            var radius = ctx.temp(GlslType.FLOAT, Contact.radius(this, ctx, vfx));
            vfx.read(VFXAttributes.SPIN);
            var spin = vfx.write(VFXAttributes.SPIN);
            ctx.line((isLevel() ? "" : "if (" + vfx.read(VFXAttributes.COLLIDED) + ") ") + spin + " = pv_rolling(" + vfx.read(VFXAttributes.VELOCITY)
                    + ", pv_direction(" + normal + "), " + radius + ");");
            var before = vfx.read(VFXAttributes.ORIENTATION);
            ctx.line(vfx.write(VFXAttributes.ORIENTATION) + " = pv_spun(" + before + ", " + spin + ", 0.0, " + vfx.deltaTime() + ");");
        });
    }
}
