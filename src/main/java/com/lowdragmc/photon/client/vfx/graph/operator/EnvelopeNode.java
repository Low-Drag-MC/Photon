package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.SystemValue;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import java.util.List;

/** 0, up to 1, and back to 0: what comes and goes. */
@NodeAttribute(name = "vfx_envelope", group = "vfx_operator/vfx_particle", graphTypes = VFXGraph.class, priority = 7)
public class EnvelopeNode extends VFXOperator {
    public static final String BY = "by";
    public static final String LIFE = "Life";
    public static final String UNTIL = "until";
    public static final String MOMENT = "A Moment";
    public static final String STOPPED = "Stopped";
    public static final String FOREVER = "Forever";
    public static final String EASED = "eased";
    public static final String LOWEST = "lowest";
    public static final String HIGHEST = "highest";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, BY, List.of(LIFE, AGE, EFFECT_TIME, CUSTOM));
        choice(context, UNTIL, List.of(MOMENT, STOPPED, FOREVER));
        context.addOption(EASED, TypeHandles.BOOL).withDefaultValue(true).build();
    }

    private String until() {
        return option(UNTIL, String.class, MOMENT);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        if (option(BY, String.class, LIFE).equals(CUSTOM)) number(context, "time", 0f);
        number(context, "begins", 0f);
        number(context, "rise", 0.2f);
        if (until().equals(MOMENT)) number(context, "ends", 1f);
        if (!until().equals(FOREVER)) number(context, "fall", 0.3f);
        number(context, LOWEST, 0f);
        number(context, HIGHEST, 1f);
        context.addOutputPort("value", TypeHandles.FLOAT);
        context.addOutputPort("over", TypeHandles.BOOL);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var time = ctx.temp(GlslType.FLOAT, switch (option(BY, String.class, LIFE)) {
            case AGE -> vfx.read(VFXAttributes.AGE).code();
            case EFFECT_TIME -> vfx.system(SystemValue.TIME).code();
            case CUSTOM -> ctx.input("time").code();
            default -> "clamp(" + vfx.read(VFXAttributes.AGE) + " / max(" + vfx.read(VFXAttributes.LIFETIME) + ", 1e-6), 0.0, 1.0)";
        });
        var since = ctx.temp(GlslType.FLOAT, time + " - " + ctx.input("begins"));
        var value = ctx.temp(GlslType.FLOAT, ramp(ctx, since.code(), "rise"));
        var left = switch (until()) {
            case STOPPED -> {
                var stopped = vfx.system(SystemValue.STOPPED);
                yield ctx.temp(GlslType.FLOAT, "(" + stopped + " > 0.0 ? " + ctx.input("fall") + " - " + stopped + " : 1e9)");
            }
            case FOREVER -> null;
            default -> ctx.temp(GlslType.FLOAT, ctx.input("ends") + " - " + time);
        };
        if (left != null) ctx.line(value + " = min(" + value + ", " + ramp(ctx, left.code(), "fall") + ");");
        ctx.output("value", ctx.temp(GlslType.FLOAT, "mix(" + ctx.input(LOWEST) + ", " + ctx.input(HIGHEST) + ", "
                + (option(EASED, Boolean.class, true) ? value + " * " + value + " * (3.0 - 2.0 * " + value + ")" : value.code()) + ")"));
        ctx.output("over", new ShaderExpr(left == null ? "false" : "(" + left + " <= 0.0)", GlslType.BOOL));
    }

    private static String ramp(ShaderCompileContext ctx, String since, String length) {
        var by = ctx.temp(GlslType.FLOAT, ctx.input(length).code());
        return "(" + by + " > 0.0 ? clamp(" + since + " / " + by + ", 0.0, 1.0) : step(0.0, " + since + "))";
    }
}
