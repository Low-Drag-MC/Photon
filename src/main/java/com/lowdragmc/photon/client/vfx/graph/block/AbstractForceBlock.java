package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import java.util.List;

public abstract class AbstractForceBlock extends VFXBlock {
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
        if (isWind()) {
            drift(ctx, vfx, vector);
        } else {
            vfx.read(VFXAttributes.VELOCITY);
            ctx.line(vfx.write(VFXAttributes.VELOCITY) + " += " + vector + " * (" + vfx.deltaTime() + " / " + mass(vfx) + ");");
        }
    }

    /** Has the particle take on a velocity, the faster the higher the {@code drag} input is. */
    protected static void drift(ShaderCompileContext ctx, VFXScope vfx, String wind) {
        var velocity = vfx.read(VFXAttributes.VELOCITY);
        ctx.line(vfx.write(VFXAttributes.VELOCITY) + " += (" + wind + " - " + velocity + ") * (1.0 - exp(-max(" + ctx.input("drag") + ", 0.0) * "
                + vfx.deltaTime() + " / " + mass(vfx) + "));");
    }

    /** Has it drift in a wind that is only there, and lets go of what leaves it. {@code holds} is 0 to 1. */
    protected static void blow(ShaderCompileContext ctx, VFXScope vfx, String wind, String holds) {
        var velocity = vfx.read(VFXAttributes.VELOCITY);
        ctx.line(vfx.write(VFXAttributes.VELOCITY) + " += (" + wind + " - " + velocity + ") * (1.0 - exp(-max(" + ctx.input("drag") + ", 0.0) * " + holds + " * "
                + vfx.deltaTime() + " / " + mass(vfx) + "));");
    }

    /** 1 at the middle to 0 at the {@code radius} input, by the {@code falloff} power; 1 everywhere without a radius. */
    protected final String falloff(ShaderCompileContext ctx, VFXScope vfx, String distance) {
        var radius = ctx.temp(GlslType.FLOAT, ctx.input("radius") + scale(vfx));
        return "(" + radius + " <= 0.0 ? 1.0 : pow(clamp(1.0 - " + distance + " / " + radius + ", 0.0, 1.0), max("
                + ctx.input("falloff") + ", 1e-4)))";
    }
}
