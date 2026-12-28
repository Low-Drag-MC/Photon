package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import java.util.List;

/** What every collision block asks for and does once something is hit, whatever it was. */
final class Contact {
    private static final String RADIUS = "radiusFrom";
    private static final String NONE = "Nothing";
    private static final String SIZE = "Size";
    private static final String INPUT = "Input";
    private static final String KILL = "kill";

    private Contact() {
    }

    static void options(VFXBlock block, IOptionDefinitionContext context) {
        block.choice(context, RADIUS, List.of(SIZE, NONE, INPUT));
        block.flag(context, KILL, false);
    }

    static void ports(VFXBlock block, IPortDefinitionContext context) {
        if (INPUT.equals(block.option(RADIUS, String.class, SIZE))) VFXBlock.number(context, "particleRadius", 0.1f);
        VFXBlock.number(context, "bounce", 0.5f);
        VFXBlock.number(context, "friction", 0.1f);
        VFXBlock.number(context, "lifetimeLoss", 0f);
    }

    /** How often a particle can bounce within one step: off a floor, a wall and another one. */
    private static final int BOUNCES = 3;

    /**
     * Stops the particle at the first thing in its way, and again on the way it takes from there.
     *
     * @param sweep finds it, a {@code PD_Hit} in world axes
     */
    static void sweep(VFXBlock block, ShaderCompileContext ctx, VFXScope vfx, Sweep sweep) {
        var scale = ctx.temp(GlslType.FLOAT, "length(" + vfx.simulationToWorld(new ShaderExpr("vec3(0.0, 1.0, 0.0)", GlslType.VEC3),
                Meaning.DIRECTION) + ")");
        var radius = ctx.temp(GlslType.FLOAT, radius(block, ctx, vfx) + " * " + scale);
        var from = ctx.temp(GlslType.VEC3, vfx.simulationToWorld(vfx.readStart(VFXAttributes.POSITION), Meaning.POSITION).code());
        var rest = ctx.temp(GlslType.FLOAT, vfx.deltaTime().code());
        ctx.line("for (int bounce = 0; bounce <= " + BOUNCES + " && p_alive; bounce++) {");
        var to = ctx.temp(GlslType.VEC3, vfx.simulationToWorld(next(ctx, vfx), Meaning.POSITION).code());
        ctx.line("PD_Hit hit = PD_MISS;");
        sweep.emit(from.code(), to.code(), radius.code(), rest.code());
        ctx.line("if (hit.time > 1.0) break;");
        // what it hit goes on moving for the rest of the step
        var distance = ctx.temp(GlslType.FLOAT, "(dot(" + to + " - " + from + " - hit.velocity * " + rest
                + ", hit.normal) * (1.0 - hit.time) - hit.depth) / max(" + scale + ", 1e-6)");
        ctx.line(from + " = mix(" + from + ", " + to + ", hit.time) + hit.normal * hit.depth;");
        ctx.line(rest + " *= 1.0 - hit.time;");
        // too narrow to get out of in one step: it waits where it is instead of going through
        ctx.line("if (bounce == " + BOUNCES + ") {");
        ctx.line(vfx.write(VFXAttributes.POSITION) + " += " + vfx.worldToSimulation(new ShaderExpr("(" + from + " + hit.velocity * " + rest
                + " - " + to + ")", GlslType.VEC3), Meaning.DIRECTION) + ";");
        ctx.line("break;");
        ctx.line("}");
        respond(block, ctx, vfx, distance.code(),
                "pv_direction(" + vfx.worldToSimulation(new ShaderExpr("hit.normal", GlslType.VEC3), Meaning.DIRECTION) + ")",
                vfx.worldToSimulation(new ShaderExpr("hit.velocity", GlslType.VEC3), Meaning.DIRECTION));
        ctx.line("}");
    }

    interface Sweep {
        /**
         * Emits what assigns {@code hit}, given where the particle comes from, where it goes to and how large it is.
         *
         * @param rest the seconds it has for the way
         */
        void emit(String from, String to, String radius, String rest);
    }

    /** Where the particle gets to in this step if nothing is in the way. */
    static ShaderExpr next(ShaderCompileContext ctx, VFXScope vfx) {
        var position = vfx.read(VFXAttributes.POSITION);
        return !vfx.moves() || !vfx.isWritten(VFXAttributes.VELOCITY) ? position : ctx.temp(GlslType.VEC3,
                position + " + " + vfx.read(VFXAttributes.VELOCITY) + " * " + vfx.deltaTime());
    }

    /** How far from its position a particle touches things. */
    static String radius(VFXBlock block, ShaderCompileContext ctx, VFXScope vfx) {
        return switch (block.option(RADIUS, String.class, SIZE)) {
            case NONE -> "0.0";
            case INPUT -> ctx.input("particleRadius").code();
            default -> "0.5 * " + vfx.read(VFXAttributes.SIZE);
        };
    }

    /**
     * Emits the answer to a contact, for inside the {@code if} that found it. The step is split where they touch: the
     * speed at that moment bounces, and the rest of the step goes on from there. With the speed at the end of it
     * instead, gravity keeps what lies on the ground jumping. A stage that does not move particles only puts them back.
     *
     * @param distance how far {@link #next} is from touching, below zero; in simulation space, as is
     * @param normal   the direction out, of length one
     */
    static void respond(VFXBlock block, ShaderCompileContext ctx, VFXScope vfx, String distance, String normal) {
        respond(block, ctx, vfx, distance, normal, new ShaderExpr("vec3(0.0)", GlslType.VEC3));
    }

    /** @param moving the velocity of what was hit, in simulation space */
    static void respond(VFXBlock block, ShaderCompileContext ctx, VFXScope vfx, String distance, String normal, ShaderExpr moving) {
        var n = ctx.temp(GlslType.VEC3, normal);
        var push = ctx.temp(GlslType.FLOAT, "-" + distance);
        if (vfx.isWritten(VFXAttributes.VELOCITY)) {
            var other = ctx.temp(GlslType.VEC3, moving.code());
            var velocity = "(" + vfx.read(VFXAttributes.VELOCITY) + " - " + other + ")";
            var dt = vfx.deltaTime();
            var into = ctx.temp(GlslType.FLOAT, "dot(" + velocity + ", " + n + ")");
            ctx.line("if (" + into + " < 0.0) {");
            var before = ctx.temp(GlslType.FLOAT, "dot(" + vfx.readStart(VFXAttributes.VELOCITY) + " - " + other + ", " + n + ")");
            var left = ctx.temp(GlslType.FLOAT, !vfx.moves() ? "0.0"
                    : "clamp(" + distance + " / (" + into + " * max(" + dt + ", 1e-6)), 0.0, 1.0)");
            var out = ctx.temp(GlslType.FLOAT, "max((" + into + " - " + before + ") * " + left + " - mix(" + into + ", min("
                    + before + ", 0.0), " + left + ") * max(" + ctx.input("bounce") + ", 0.0), 0.0)");
            if (vfx.moves()) ctx.line(push + " += (" + into + " - " + out + " * (1.0 - " + left + ")) * " + dt + ";");
            var was = ctx.temp(GlslType.VEC3, vfx.read(VFXAttributes.VELOCITY).code());
            ctx.line(vfx.write(VFXAttributes.VELOCITY) + " = (" + velocity + " - " + n + " * " + into + ") * clamp(1.0 - "
                    + ctx.input("friction") + ", 0.0, 1.0) + " + n + " * " + out + " + " + other + ";");
            // or the next contact of this step would take the bounce for a force
            ctx.line(vfx.writeStart(VFXAttributes.VELOCITY) + " += " + vfx.read(VFXAttributes.VELOCITY) + " - " + was + ";");
            ctx.line("}");
        }
        ctx.line(vfx.write(VFXAttributes.POSITION) + " += " + n + " * " + push + ";");
        vfx.read(VFXAttributes.COLLISIONS);
        ctx.line(vfx.write(VFXAttributes.COLLISIONS) + "++;");
        ctx.line(vfx.write(VFXAttributes.COLLIDED) + " = true;");
        ctx.line(vfx.write(VFXAttributes.DIRECTION) + " = " + n + ";");
        vfx.read(VFXAttributes.AGE);
        ctx.line(vfx.write(VFXAttributes.AGE) + " += max(" + ctx.input("lifetimeLoss") + ", 0.0) * " + vfx.read(VFXAttributes.LIFETIME) + ";");
        if (block.option(KILL, Boolean.class, false)) vfx.kill();
    }
}
