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

public final class Contact {
    public static final String RADIUS = "radiusFrom";
    /** For what is to lie on the ground instead of standing over it on a corner of its own. */
    public static final String THIN = "Thinnest Side";
    private static final String NONE = "Nothing";
    private static final String SIZE = "Size";
    public static final String INPUT = "Input";
    /** That of the turned piece itself, so that it lies as it looks. */
    public static final String BOX = "Box";
    private static final String KILL = "kill";

    private Contact() {
    }

    static void options(VFXBlock block, IOptionDefinitionContext context) {
        options(block, context, List.of(SIZE, THIN, NONE, INPUT));
    }

    /** For a {@link Sweep} that takes a radius for each of the world's axes. */
    static void boxOptions(VFXBlock block, IOptionDefinitionContext context) {
        options(block, context, List.of(SIZE, THIN, BOX, NONE, INPUT));
    }

    private static void options(VFXBlock block, IOptionDefinitionContext context, List<String> radii) {
        block.choice(context, RADIUS, radii);
        block.flag(context, KILL, false);
    }

    static void radiusOption(VFXBlock block, IOptionDefinitionContext context) {
        block.choice(context, RADIUS, List.of(SIZE, INPUT));
    }

    static void radiusPort(VFXBlock block, IPortDefinitionContext context) {
        if (INPUT.equals(block.option(RADIUS, String.class, SIZE))) VFXBlock.number(context, "particleRadius", 0.1f);
    }

    static void ports(VFXBlock block, IPortDefinitionContext context) {
        radiusPort(block, context);
        VFXBlock.number(context, "bounce", 0.5f);
        VFXBlock.number(context, "friction", 0.1f);
        VFXBlock.number(context, "lifetimeLoss", 0f);
    }

    /** How often a particle can bounce within one step: off a floor, a wall and another one. */
    private static final int BOUNCES = 3;
    /** Seconds without a touch after which the next one is a hit. */
    private static final float LET_GO = 0.1f;
    /** Blocks a second at which it is one in any case. More than gravity gives what lies there in one step. */
    private static final float HARD = 2;

    /** @param sweep finds what is in the way, a {@code PD_Hit} in world axes */
    static void sweep(VFXBlock block, ShaderCompileContext ctx, VFXScope vfx, Sweep sweep) {
        var radius = BOX.equals(block.option(RADIUS, String.class, SIZE)) ? ctx.temp(GlslType.VEC3, "pd_boxReach(" + axes(vfx) + ", 0.5 * "
                + vfx.read(VFXAttributes.SIZE) + " * abs(" + vfx.read(VFXAttributes.SCALE) + "))")
                : ctx.temp(GlslType.FLOAT, radius(block, ctx, vfx) + " * " + vfx.worldLength());
        var from = ctx.temp(GlslType.VEC3, vfx.simulationToWorld(vfx.readStart(VFXAttributes.POSITION), Meaning.POSITION).code());
        var rest = ctx.temp(GlslType.FLOAT, vfx.deltaTime().code());
        ctx.line("for (int bounce = 0; bounce <= " + BOUNCES + " && p_alive; bounce++) {");
        var to = ctx.temp(GlslType.VEC3, vfx.simulationToWorld(next(ctx, vfx), Meaning.POSITION).code());
        ctx.line("PD_Hit hit = PD_MISS;");
        sweep.emit(from.code(), to.code(), radius.code(), rest.code());
        ctx.line("if (hit.time > 1.0) break;");
        var normal = ctx.temp(GlslType.VEC3, vfx.worldToSimulation(new ShaderExpr("hit.normal", GlslType.VEC3), Meaning.DIRECTION).code());
        // what it hit goes on moving for the rest of the step
        var distance = ctx.temp(GlslType.FLOAT, "(dot(" + to + " - " + from + " - hit.velocity * " + rest
                + ", hit.normal) * (1.0 - hit.time) - hit.depth) * length(" + normal + ")");
        ctx.line(from + " = mix(" + from + ", " + to + ", hit.time) + hit.normal * hit.depth;");
        ctx.line(rest + " *= 1.0 - hit.time;");
        // too narrow to get out of in one step: it waits where it is instead of going through
        ctx.line("if (bounce == " + BOUNCES + ") {");
        ctx.line(vfx.write(VFXAttributes.POSITION) + " += " + vfx.worldToSimulation(new ShaderExpr("(" + from + " + hit.velocity * " + rest
                + " - " + to + ")", GlslType.VEC3), Meaning.DIRECTION) + ";");
        ctx.line("break;");
        ctx.line("}");
        respond(block, ctx, vfx, distance.code(),
                "pv_direction(" + normal + ")",
                vfx.worldToSimulation(new ShaderExpr("hit.velocity", GlslType.VEC3), Meaning.DIRECTION));
        ctx.line("}");
    }

    /** Of the particle's box, in the world and as long as it is there. */
    private static String axes(VFXScope vfx) {
        var turn = vfx.isWritten(VFXAttributes.ANGLE) ? "pv_multiply(" + vfx.read(VFXAttributes.ORIENTATION) + ", pv_euler(" + vfx.read(VFXAttributes.ANGLE) + "))"
                : vfx.read(VFXAttributes.ORIENTATION).code();
        var axes = new String[3];
        for (int i = 0; i < 3; i++) {
            axes[i] = vfx.simulationToWorld(new ShaderExpr("pv_rotate(" + turn + ", vec3(" + (i == 0 ? "1.0, 0.0, 0.0" : i == 1 ? "0.0, 1.0, 0.0" : "0.0, 0.0, 1.0")
                    + "))", GlslType.VEC3), Meaning.DIRECTION).code();
        }
        return "mat3(" + String.join(", ", axes) + ")";
    }

    interface Sweep {
        /**
         * Emits what assigns {@code hit}.
         *
         * @param rest the seconds the particle has for the way
         */
        void emit(String from, String to, String radius, String rest);
    }

    /** Where the particle gets to in this step if nothing is in the way. */
    private static ShaderExpr next(ShaderCompileContext ctx, VFXScope vfx) {
        var position = vfx.read(VFXAttributes.POSITION);
        return !vfx.moves() || !vfx.isWritten(VFXAttributes.VELOCITY) ? position : ctx.temp(GlslType.VEC3,
                position + " + " + vfx.read(VFXAttributes.VELOCITY) + " * " + vfx.deltaTime());
    }

    static String radius(VFXBlock block, ShaderCompileContext ctx, VFXScope vfx) {
        return switch (block.option(RADIUS, String.class, SIZE)) {
            case NONE -> "0.0";
            case INPUT -> ctx.input("particleRadius").code();
            case THIN -> {
                var scale = vfx.read(VFXAttributes.SCALE);
                yield "0.5 * " + vfx.read(VFXAttributes.SIZE) + " * min(abs(" + scale + ".x), min(abs(" + scale + ".y), abs(" + scale + ".z)))";
            }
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
     * @param moving   the velocity of what was hit
     */
    private static void respond(VFXBlock block, ShaderCompileContext ctx, VFXScope vfx, String distance, String normal, ShaderExpr moving) {
        var n = ctx.temp(GlslType.VEC3, normal);
        var push = ctx.temp(GlslType.FLOAT, "-" + distance);
        var speed = "0.0";
        if (vfx.isWritten(VFXAttributes.VELOCITY)) {
            var other = ctx.temp(GlslType.VEC3, moving.code());
            var velocity = "(" + vfx.read(VFXAttributes.VELOCITY) + " - " + other + ")";
            var dt = vfx.deltaTime();
            var into = ctx.temp(GlslType.FLOAT, "dot(" + velocity + ", " + n + ")");
            speed = "-" + into + " * " + vfx.worldLength();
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
        ctx.line(vfx.write(VFXAttributes.DIRECTION) + " = " + n + ";");
        touch(ctx, vfx, speed, () -> {
            vfx.read(VFXAttributes.AGE);
            ctx.line(vfx.write(VFXAttributes.AGE) + " += max(" + ctx.input("lifetimeLoss") + ", 0.0) * " + vfx.read(VFXAttributes.LIFETIME) + ";");
        });
        if (block.option(KILL, Boolean.class, false)) vfx.kill();
    }

    /**
     * Emits that the particle touches something. That is a hit unless it did so just before: what lies on the ground
     * does not hit it again and again, as often as there are steps.
     *
     * @param speed at which it runs into that, in the world
     * @param hit   what a hit does
     */
    static void touch(ShaderCompileContext ctx, VFXScope vfx, String speed, Runnable hit) {
        ctx.line("if (" + vfx.read(VFXAttributes.SINCE_TOUCH) + " > " + LET_GO + " || " + speed + " > " + HARD + ") {");
        vfx.read(VFXAttributes.COLLISIONS);
        ctx.line(vfx.write(VFXAttributes.COLLISIONS) + "++;");
        ctx.line(vfx.write(VFXAttributes.HIT) + " = true;");
        hit.run();
        ctx.line("}");
        ctx.line(vfx.write(VFXAttributes.SINCE_TOUCH) + " = 0.0;");
        ctx.line(vfx.write(VFXAttributes.COLLIDED) + " = true;");
    }
}
