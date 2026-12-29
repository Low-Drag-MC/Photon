package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.SystemValue;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.StripData.Link;
import com.lowdragmc.photon.client.vfx.graph.StripPlace;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import java.util.List;

/**
 * Has a strip stand on its first point like a blade of grass: the wind bends it into an arc, whoever walks into it
 * pushes it aside, and it swings back. It is always as long as it was.
 */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_bend", group = "vfx_block/vfx_force", graphTypes = VFXGraph.class, priority = 23)
public class BendBlock extends VFXBlock {
    public static final String STANDS = "stands";
    public static final String FIRST_POINT = "On Its First Point";
    /** For thousands of them: nobody has to look up who is first. */
    public static final String BIRTHPLACE = "Where It Began";
    public static final String GIVES_WAY = "givesWay";

    /** How far it leans, in radians at the tip, and how fast that changes. For others to read, as {@code lean} of its own. */
    private static final VFXAttribute LEAN = VFXAttribute.custom("lean", GlslType.VEC3);
    private static final VFXAttribute SPEED = VFXAttribute.custom("leanSpeed", GlslType.VEC3);
    private static final VFXAttribute ROOT = new VFXAttribute("bendRoot", GlslType.VEC3, "vec3(0.0)", Meaning.POSITION, null);

    private String stands() {
        return option(STANDS, String.class, FIRST_POINT);
    }

    private boolean givesWay() {
        return option(GIVES_WAY, Boolean.class, false);
    }

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, STANDS, List.of(FIRST_POINT, BIRTHPLACE, PinBlock.PLACE));
        flag(context, GIVES_WAY, false);
        if (givesWay()) EntityOptions.define(context, this::choice);
        spaceOption(context);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        if (stands().equals(PinBlock.PLACE)) vector(context, "place", 0, 0, 0);
        number(context, "length", 1f);
        vector(context, "up", 0, 1, 0);
        vector(context, "wind", 0, 0, 0);
        number(context, "give", 0.2f);
        number(context, "flutter", 0.25f);
        number(context, "swings", 1.3f);
        number(context, "damping", 0.35f);
        number(context, "mostAngle", 85f);
        if (givesWay()) number(context, "reach", 0.45f);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        vfx.include("photon:vfx/strips.glsl");
        var strip = StripPlace.of(ctx, vfx);
        var root = ctx.temp(GlslType.VEC3, vfx.read(VFXAttributes.POSITION).code());
        if (stands().equals(PinBlock.PLACE)) {
            ctx.line(root + " = " + vfx.toSimulation(ctx.input("place"), Meaning.POSITION, space()) + ";");
        } else if (stands().equals(BIRTHPLACE)) {
            ctx.line("if (" + vfx.isNewborn() + ") " + vfx.write(ROOT) + " = " + root + ";");
            ctx.line(root + " = " + vfx.read(ROOT) + ";");
        } else {
            // kept for when that one is gone: the next of those born together is not where the strip stands
            var first = ctx.temp(GlslType.INT, vfx.own().living(vfx.strips().link(new ShaderExpr("int(pv_slot)", GlslType.INT), Link.FIRST)).code());
            ctx.line("if (" + strip.place() + " == 0) " + vfx.write(ROOT) + " = " + root + ";");
            var isFirst = vfx.perStrip() == 0 ? "" : " && uint(" + vfx.own().read(VFXAttributes.PARTICLE_ID, first) + ") % " + vfx.perStrip() + "u == 0u";
            ctx.line("else if (" + first + " >= 0" + isFirst + ") " + vfx.write(ROOT) + " = " + vfx.own().read(VFXAttributes.POSITION, first) + ";");
            ctx.line("else if (" + vfx.isNewborn() + ") " + vfx.write(ROOT) + " = " + root + ";");
            ctx.line(root + " = " + vfx.read(ROOT) + ";");
        }
        var length = ctx.temp(GlslType.FLOAT, "max(" + ctx.input("length") + scale(vfx) + ", 0.0)");
        var up = ctx.temp(GlslType.VEC3, "pv_direction(" + vfx.toSimulation(ctx.input("up"), Meaning.DIRECTION, space()) + ")");
        var wind = ctx.temp(GlslType.VEC3, vfx.toSimulation(ctx.input("wind"), Meaning.DIRECTION, space()).code());
        ctx.line(wind + " = (" + wind + " - " + up + " * dot(" + wind + ", " + up + ")) * " + ctx.input("give") + ";");
        var key = vfx.stripKey();
        ctx.line(wind + " += cross(" + up + ", " + wind + ") * (" + ctx.input("flutter") + " * sin(" + vfx.system(SystemValue.TIME) + " * mix(9.0, 14.0, pv_randomOf(" + key
                + ", 1u)) + 6.2831853 * pv_randomOf(" + key + ", 2u)));");
        if (givesWay()) giveWay(ctx, vfx, root, up, length, wind);
        var lean = vfx.write(LEAN);
        vfx.read(LEAN);
        var speed = vfx.write(SPEED);
        vfx.read(SPEED);
        var swings = ctx.temp(GlslType.FLOAT, ctx.input("swings").code());
        var damping = ctx.temp(GlslType.FLOAT, ctx.input("damping").code());
        ctx.line("if (" + vfx.isNewborn() + ") " + lean + " = " + wind + ";");
        ctx.line("else pv_swing(" + lean + ", " + speed + ", " + wind + ", " + swings + ", " + damping + ", " + vfx.deltaTime() + ");");
        var side = ctx.temp(GlslType.VEC3, lean + " - " + up + " * dot(" + lean + ", " + up + ")");
        var far = ctx.temp(GlslType.FLOAT, "length(" + side + ")");
        // the farther it leans, the harder it gets to lean farther
        var most = ctx.temp(GlslType.FLOAT, "radians(clamp(" + ctx.input("mostAngle") + ", 0.1, 180.0))");
        var angle = ctx.temp(GlslType.FLOAT, most + " * (1.0 - exp(-" + far + " / " + most + "))");
        ctx.line(side + " /= max(" + far + ", 1e-6);");
        var bent = ctx.temp(GlslType.VEC2, "pv_bent(" + angle + ", " + strip.along() + ")");
        ctx.line(vfx.write(VFXAttributes.POSITION) + " = " + root + " + (" + side + " * " + bent + ".x + " + up + " * " + bent + ".y) * " + length + ";");
        ctx.line(vfx.write(VFXAttributes.DIRECTION) + " = " + up + " * cos(" + angle + " * " + strip.along() + ") + " + side + " * sin(" + angle + " * " + strip.along() + ");");
        vfx.place();
    }

    /** Whoever is closest to its middle pushes it away from theirs, as far as it takes to lie down when they are in it. */
    private void giveWay(ShaderCompileContext ctx, VFXScope vfx, ShaderExpr root, ShaderExpr up, ShaderExpr length, ShaderExpr target) {
        var bodies = EntityOptions.read(getNodeModel());
        vfx.use(bodies);
        var middle = ctx.temp(GlslType.VEC3, vfx.simulationToWorld(new ShaderExpr("(" + root + " + " + up + " * (0.5 * " + length + "))", GlslType.VEC3), Meaning.POSITION).code());
        var gap = ctx.temp(GlslType.FLOAT, "0.0");
        var index = ctx.temp(GlslType.INT, "pd_" + bodies.name() + "Nearest(" + middle + ", " + gap + ")");
        var reach = ctx.temp(GlslType.FLOAT, "max(" + ctx.input("reach") + scale(vfx) + " * " + vfx.worldLength() + ", 1e-3)");
        ctx.line("if (" + index + " >= 0 && " + gap + " < " + reach + ") {");
        var away = vfx.worldToSimulation(new ShaderExpr("(" + middle + " - pd_" + bodies.name() + "[" + index + "].center)", GlslType.VEC3), Meaning.DIRECTION);
        ctx.line("vec3 away = " + away + ";");
        ctx.line("away -= " + up + " * dot(away, " + up + ");");
        ctx.line("if (dot(away, away) < 1e-8) away = pv_perpendicular(" + up + ");");
        ctx.line(target + " += normalize(away) * (1.5 * (1.0 - smoothstep(-0.1, 1.0, " + gap + " / " + reach + ")));");
        ctx.line("}");
    }
}
