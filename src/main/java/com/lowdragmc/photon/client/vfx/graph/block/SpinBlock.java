package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import java.util.List;

/** Keeps pieces turning, until they hit the ground and come to lie on it. */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_spin", group = "vfx_block/vfx_orientation", graphTypes = VFXGraph.class, priority = 8)
public class SpinBlock extends VFXBlock {
    public static final String ABOUT = "about";
    public static final String RANDOM = "Random";
    public static final String OVER = "Head Over Heels";
    public static final String FLIGHT = "Way Flown";
    public static final String AXIS = "Axis";
    public static final String SETTLE = "settle";
    public static final String SIDE = "On a Side";
    public static final String FACE = "On its Face";
    public static final String NEVER = "Never";

    /** Seconds of rubbing on the ground that one bounce is worth, whatever the length of the step. */
    private static final float BOUNCE = 0.05f;
    private static final float SETTLING = 12;

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, ABOUT, List.of(RANDOM, OVER, FLIGHT, AXIS));
        choice(context, SETTLE, List.of(SIDE, FACE, NEVER));
        if (about().equals(AXIS)) spaceOption(context);
    }

    private String about() {
        return option(ABOUT, String.class, RANDOM);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        if (about().equals(AXIS)) vector(context, "axis", 0, 1, 0);
        number(context, "min", 180f);
        number(context, "max", 720f);
        number(context, "airDrag", 0f);
        number(context, "contact", 8f);
    }

    /** What it touched in this step is only known after everything else. */
    @Override
    public boolean isLast() {
        return true;
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        vfx.include("photon:vfx/turn.glsl");
        onceForLiving(ctx, vfx, () -> turn(ctx, vfx));
    }

    private void turn(ShaderCompileContext ctx, VFXScope vfx) {
        var velocity = vfx.read(VFXAttributes.VELOCITY);
        var speed = ctx.temp(GlslType.FLOAT, "mix(" + ctx.input("min") + ", " + ctx.input("max") + ", " + vfx.random(2) + ")");
        var any = "pv_onSphere(" + vfx.random(0) + ", " + vfx.random(1) + ")";
        var axis = ctx.temp(GlslType.VEC3, switch (about()) {
            case OVER -> "cross(" + vfx.toSimulation(new ShaderExpr("vec3(0.0, 1.0, 0.0)", GlslType.VEC3), Meaning.DIRECTION, VFXSpace.WORLD) + ", " + velocity + ")";
            case FLIGHT -> velocity.code();
            case AXIS -> vfx.toSimulation(ctx.input("axis"), Meaning.DIRECTION, space()).code();
            default -> any;
        });
        boolean flight = about().equals(FLIGHT);
        if (about().equals(OVER)) ctx.line("if (dot(" + axis + ", " + axis + ") < 1e-8) " + axis + " = " + any + ";");
        vfx.read(VFXAttributes.SPIN);
        var spin = vfx.write(VFXAttributes.SPIN);
        ctx.line("if (" + vfx.isNewborn() + ") " + spin + " += pv_direction(" + axis + ") * " + speed + ";");
        if (flight) ctx.line("else if (dot(" + axis + ", " + axis + ") > 1e-6) " + spin + " = normalize(" + axis + ") * (length(" + spin + ") * (" + speed + " < 0.0 ? -1.0 : 1.0));");

        var loss = ctx.temp(GlslType.FLOAT, "max(" + ctx.input("airDrag") + ", 0.0)");
        var contact = ctx.temp(GlslType.FLOAT, "max(" + ctx.input("contact") + ", 0.0)");
        var normal = ctx.temp(GlslType.VEC3, "pv_direction(" + vfx.read(VFXAttributes.DIRECTION) + ")");
        var rests = ctx.temp(GlslType.BOOL, vfx.read(VFXAttributes.COLLIDED) + " && dot(" + velocity + ", " + normal + ") < 0.05");
        ctx.line("if (" + rests + ") " + loss + " += " + contact + ";");
        ctx.line("else if (" + vfx.read(VFXAttributes.COLLIDED) + ") {");
        // the ground takes hold of it, so that it goes on turning the way it flies
        var caught = ctx.temp(GlslType.VEC3, flight ? "vec3(0.0)" : "pv_rolling(" + velocity + ", " + normal + ", 0.5 * " + vfx.read(VFXAttributes.SIZE) + ")");
        ctx.line(spin + " = mix(" + caught + " * min(1.0, 1440.0 / max(length(" + caught + "), 1.0)), " + spin + ", exp(-" + contact + " * " + BOUNCE + "));");
        ctx.line("}");
        vfx.read(VFXAttributes.ORIENTATION);
        var orientation = vfx.write(VFXAttributes.ORIENTATION);
        ctx.line(orientation + " = pv_spun(" + orientation + ", " + spin + ", " + loss + ", " + vfx.deltaTime() + ");");
        ctx.line(spin + " *= exp(-" + loss + " * " + vfx.deltaTime() + ");");
        if (!option(SETTLE, String.class, SIDE).equals(NEVER)) settle(ctx, vfx, rests, normal, orientation, spin);
    }

    private void settle(ShaderCompileContext ctx, VFXScope vfx, ShaderExpr rests, ShaderExpr normal, String orientation, String spin) {
        vfx.include("photon:vfx/approach.glsl");
        ctx.line("if (" + rests + ") {");
        var body = vfx.isWritten(VFXAttributes.ANGLE) ? "pv_multiply(" + orientation + ", pv_euler(" + vfx.read(VFXAttributes.ANGLE) + "))" : orientation;
        var lie = ctx.temp(GlslType.VEC4, "pv_multiply(pv_toLie(" + body + ", " + normal + ", " + vfx.read(VFXAttributes.SCALE) + ", "
                + option(SETTLE, String.class, SIDE).equals(FACE) + "), " + orientation + ")");
        // only what has all but stopped tips over
        ctx.line(orientation + " = pv_approachTurnSmoothly(" + orientation + ", " + lie + ", vec2(" + SETTLING + " * (1.0 - smoothstep(60.0, 360.0, length("
                + spin + "))) * " + vfx.deltaTime() + "));");
        ctx.line("}");
    }
}
