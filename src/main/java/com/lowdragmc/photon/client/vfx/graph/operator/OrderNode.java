package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import java.util.List;

/**
 * When it is whose turn, by where they are: the front of what dissolves, a wave that runs through. It goes by where a
 * particle is when this is asked, so what flies off has to ask before that and remember.
 */
@NodeAttribute(name = "vfx_order", group = "vfx_operator/vfx_particle", graphTypes = VFXGraph.class, priority = 6)
public class OrderNode extends VFXOperator {
    public static final String BY = "by";
    public static final String DIRECTION = "Direction";
    public static final String DISTANCE = "Distance";
    public static final String CUSTOM = "Custom";
    public static final String NOTHING = "Nothing";
    public static final String BACKWARDS = "backwards";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, BY, List.of(DIRECTION, DISTANCE, CUSTOM, NOTHING));
        context.addOption(BACKWARDS, TypeHandles.BOOL).withDefaultValue(false).build();
        perOption(context);
        spaceOption(context, SPACE);
    }

    private String by() {
        return option(BY, String.class, DIRECTION);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        place(context, "position");
        switch (by()) {
            case CUSTOM -> number(context, "value", 0f);
            case NOTHING -> { }
            default -> {
                if (by().equals(DIRECTION)) vector(context, "direction", 0, 1, 0);
                vector(context, "center", 0, 0, 0);
                vector(context, "size", 2, 2, 2);
            }
        }
        number(context, "patches", 0.2f);
        number(context, "patchSize", 0.4f);
        number(context, "random", 0.1f);
        number(context, "begins", 0f);
        number(context, "lasts", 2f);
        context.addOutputPort("order", TypeHandles.FLOAT);
        context.addOutputPort("when", TypeHandles.FLOAT);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        vfx.include("photon:vfx/noise.glsl");
        var at = own(ctx, vfx, "position", space(SPACE));
        var share = ctx.temp(GlslType.FLOAT, "clamp(" + switch (by()) {
            case DIRECTION -> {
                var way = ctx.temp(GlslType.VEC3, "pv_direction(" + ctx.input("direction") + ")");
                yield "dot(" + at + " - " + ctx.input("center") + ", " + way + ") / max(dot(abs(" + way + "), abs(" + ctx.input("size") + ")), 1e-4) + 0.5";
            }
            case DISTANCE -> "2.0 * distance(" + at + ", " + ctx.input("center") + ") / max(length(" + ctx.input("size") + "), 1e-4)";
            case CUSTOM -> ctx.input("value").code();
            default -> "0.0";
        } + ", 0.0, 1.0)");
        if (option(BACKWARDS, Boolean.class, false)) ctx.line(share + " = 1.0 - " + share + ";");
        var patches = ctx.temp(GlslType.FLOAT, "max(" + ctx.input("patches") + ", 0.0)");
        var random = ctx.temp(GlslType.FLOAT, "max(" + ctx.input("random") + ", 0.0)");
        var size = ctx.input("patchSize");
        var slope = ctx.temp(GlslType.VEC3, "vec3(0.0)");
        var patch = ctx.temp(GlslType.FLOAT, "0.0");
        ctx.line("if (" + patches + " > 0.0) " + patch + " = clamp(0.5 + 0.75 * pv_octaves(0, " + at + " / max(" + size + ", 1e-3), 2, 2.0, 0.5, " + slope + "), 0.0, 1.0);");
        var order = ctx.temp(GlslType.FLOAT, "(" + share + (by().equals(NOTHING) ? " * 0.0" : "") + " + " + patches + " * " + patch + " + " + random + " * " + vfx.random(0)
                + ") / max(" + (by().equals(NOTHING) ? "0.0" : "1.0") + " + " + patches + " + " + random + ", 1e-6)");
        ctx.output("order", order);
        ctx.output("when", new ShaderExpr("(" + ctx.input("begins") + " + " + order + " * " + ctx.input("lasts") + ")", GlslType.FLOAT));
    }
}
