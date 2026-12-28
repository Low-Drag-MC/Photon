package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import java.util.List;

/** What the blocks changing a velocity from outside have in common. */
public abstract class AbstractForceBlock extends VFXBlock {
    /** How a particle takes the push; not every force offers it. */
    public static final String FLOW = "applies";
    /** An acceleration, for a mass of one. */
    public static final String FORCE = "As Force";
    /** The velocity of something the particle drifts in, taking it on the faster the more drag there is. */
    public static final String WIND = "As Wind";
    protected static final List<String> FLOWS = List.of(FORCE, WIND);

    private boolean isWind() {
        return WIND.equals(option(FLOW, String.class, FORCE));
    }

    protected final void flowPorts(IPortDefinitionContext context) {
        if (isWind()) number(context, "drag", 1f);
    }

    protected static String mass(VFXScope vfx) {
        return "max(" + vfx.read(VFXAttributes.MASS) + ", 1e-4)";
    }

    /** @param vector the push, in simulation space */
    protected final void push(ShaderCompileContext ctx, VFXScope vfx, String vector) {
        var velocity = vfx.read(VFXAttributes.VELOCITY);
        var target = vfx.write(VFXAttributes.VELOCITY);
        if (isWind()) {
            ctx.line(target + " += (" + vector + " - " + velocity + ") * (1.0 - exp(-max(" + ctx.input("drag") + ", 0.0) * "
                    + vfx.deltaTime() + " / " + mass(vfx) + "));");
        } else {
            ctx.line(target + " += " + vector + " * (" + vfx.deltaTime() + " / " + mass(vfx) + ");");
        }
    }

    /** 1 at the middle to 0 at the {@code radius} input, by the {@code falloff} power; 1 everywhere without a radius. */
    protected final String falloff(ShaderCompileContext ctx, String distance) {
        var radius = ctx.temp(GlslType.FLOAT, ctx.input("radius").code());
        return "(" + radius + " <= 0.0 ? 1.0 : pow(clamp(1.0 - " + distance + " / " + radius + ", 0.0, 1.0), max("
                + ctx.input("falloff") + ", 1e-4)))";
    }
}
