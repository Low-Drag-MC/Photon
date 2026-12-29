package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.Per;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import java.util.List;
import org.joml.Vector2f;

/** A direction for each particle, strip or number, all of them within a cone or a sector: shots, jets, the rays of a scanner. */
@NodeAttribute(name = "vfx_direction", group = "vfx_operator/vfx_rotation", graphTypes = VFXGraph.class, priority = 11)
public class DirectionNode extends VFXOperator {
    public static final String WITHIN = "within";
    public static final String CONE = "Cone";
    /** As wide and as high as it is told, like what a camera sees. */
    public static final String SECTOR = "Sector";
    public static final String PATTERN = "pattern";
    public static final String RANDOM = "Random";
    public static final String EVEN = "Even";
    /** Rings around the middle of a cone, rows of a sector, one after the other. */
    public static final String LINES = "Lines";
    public static final String CUSTOM = "Custom";

    private boolean isCone() {
        return option(WITHIN, String.class, CONE).equals(CONE);
    }

    private String pattern() {
        return option(PATTERN, String.class, RANDOM);
    }

    private boolean isNumbered() {
        return option(Per.OPTION, String.class, Per.PARTICLE).equals(Per.NUMBER);
    }

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, WITHIN, List.of(CONE, SECTOR));
        choice(context, PATTERN, List.of(RANDOM, EVEN, LINES, CUSTOM));
        if (!pattern().equals(CUSTOM)) choice(context, Per.OPTION, List.of(Per.PARTICLE, Per.STRIP, Per.NUMBER));
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        vector(context, "forward", 0, 0, 1);
        if (isCone()) {
            number(context, "angle", 30f);
        } else {
            vector(context, "up", 0, 1, 0);
            number(context, "width", 60f);
            number(context, "height", 30f);
        }
        if (pattern().equals(CUSTOM)) {
            context.addInputPort("numbers", RenderTypeGraphTypes.VEC2).withDefaultValue(new Vector2f(0.5f));
        } else if (isNumbered()) {
            context.addInputPort("number", TypeHandles.INT).withDefaultValue(0);
        }
        if (pattern().equals(LINES)) {
            context.addInputPort("lines", TypeHandles.INT).withDefaultValue(8);
            context.addInputPort("perLine", TypeHandles.INT).withDefaultValue(32);
        }
        context.addOutputPort("direction", RenderTypeGraphTypes.VEC3);
        context.addOutputPort("numbers", RenderTypeGraphTypes.VEC2);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        vfx.include("photon:vfx/strips.glsl");
        var numbers = ctx.temp(GlslType.VEC2, switch (pattern()) {
            case CUSTOM -> ctx.input("numbers").code();
            case EVEN -> "pv_even(uint(" + number(ctx, vfx) + ")).xy";
            case LINES -> {
                var each = ctx.temp(GlslType.INT, "max(" + ctx.input("perLine") + ", 1)");
                var lines = ctx.temp(GlslType.INT, "max(" + ctx.input("lines") + ", 1)");
                var number = ctx.temp(GlslType.INT, "int(uint(" + number(ctx, vfx) + ") % uint(" + each + " * " + lines + "))");
                // a ring closes; a row has one at each end
                yield "vec2(" + (isCone() ? "float(" + number + " % " + each + ") / float(" + each + ")" : inTurn(number + " % " + each, each)) + ", "
                        + (isCone() ? "float(" + number + " / " + each + " + 1) / float(" + lines + ")" : inTurn(number + " / " + each, lines)) + ")";
            }
            default -> isNumbered() ? "vec2(" + drawn(ctx, vfx, 0) + ", " + drawn(ctx, vfx, 1) + ")" : "vec2(" + vfx.random(0) + ", " + vfx.random(1) + ")";
        });
        var forward = ctx.temp(GlslType.VEC3, "pv_direction(" + ctx.input("forward") + ")");
        // rings are as far apart as each other, what is strewn is as dense everywhere
        ctx.output("direction", !isCone() ? new ShaderExpr("pv_sector(" + forward + ", " + ctx.input("up") + ", radians(vec2(" + ctx.input("width") + ", " + ctx.input("height") + ")), " + numbers + ")", GlslType.VEC3)
                : pattern().equals(RANDOM) || pattern().equals(EVEN) ? new ShaderExpr("pv_cone(" + forward + ", " + ctx.input("angle") + ", " + numbers + ".yx)", GlslType.VEC3)
                : new ShaderExpr("pv_leave(" + forward + ", " + ctx.input("angle") + " * " + numbers + ".y, " + numbers + ".x)", GlslType.VEC3));
        ctx.output("numbers", numbers);
    }

    private String number(ShaderCompileContext ctx, VFXScope vfx) {
        return isNumbered() ? ctx.input("number").code() : vfx.number().code();
    }

    private String drawn(ShaderCompileContext ctx, VFXScope vfx, int index) {
        return "pv_randomOf(pv_hash(uint(" + ctx.input("number") + ") ^ pv_hash(PV_SEED)), " + vfx.salt(index) + ")";
    }

    private static String inTurn(String number, ShaderExpr count) {
        return "(" + count + " > 1 ? float(" + number + ") / float(" + count + " - 1) : 0.5)";
    }
}
