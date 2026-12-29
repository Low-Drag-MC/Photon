package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.compiler.VFXStage;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import java.util.List;

/** Up and down for as long as there is time. */
@NodeAttribute(name = "vfx_rhythm", group = "vfx_operator/vfx_system", graphTypes = VFXGraph.class, priority = 7)
public class RhythmNode extends VFXOperator {
    public static final String SHAPE = "shape";
    public static final String FLICKER = "Flicker";
    public static final String WAVE = "Wave";
    public static final String TRIANGLE = "Triangle";
    public static final String SAW = "Saw";
    public static final String PULSE = "Pulse";
    public static final String BEAT = "Beat";
    /** Whether every particle has a moment of its own to begin at. */
    public static final String APART = "apart";
    public static final String LOWEST = "lowest";
    public static final String HIGHEST = "highest";

    private String shape() {
        return option(SHAPE, String.class, FLICKER);
    }

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, SHAPE, List.of(FLICKER, WAVE, TRIANGLE, SAW, PULSE, BEAT));
        choice(context, TIME, SECONDS);
        context.addOption(APART, TypeHandles.BOOL).withDefaultValue(false).build();
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        secondsPort(context);
        number(context, LOWEST, 0f);
        number(context, HIGHEST, 1f);
        number(context, "rate", shape().equals(FLICKER) ? 12f : 1f);
        number(context, "phase", 0f);
        if (shape().equals(PULSE)) number(context, "width", 0.5f);
        if (shape().equals(BEAT)) number(context, "sharpness", 3f);
        context.addOutputPort("value", TypeHandles.FLOAT);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        boolean apart = option(APART, Boolean.class, false) && vfx.stage() != VFXStage.SPAWN;
        var rounds = ctx.temp(GlslType.FLOAT, seconds(ctx, vfx) + " * " + ctx.input("rate") + " + " + ctx.input("phase")
                + (apart && !shape().equals(FLICKER) ? " + " + vfx.random(0) : ""));
        var share = "fract(" + rounds + ")";
        ctx.output("value", ctx.temp(GlslType.FLOAT, "mix(" + ctx.input(LOWEST) + ", " + ctx.input(HIGHEST) + ", " + switch (shape()) {
            case WAVE -> "0.5 - 0.5 * cos(6.28318531 * " + share + ")";
            case TRIANGLE -> "1.0 - abs(2.0 * " + share + " - 1.0)";
            case SAW -> share;
            case PULSE -> "(" + share + " < " + ctx.input("width") + " ? 1.0 : 0.0)";
            case BEAT -> "pow(1.0 - " + share + ", max(" + ctx.input("sharpness") + ", 0.0))";
            default -> {
                vfx.include("photon:vfx/noise.glsl");
                yield "pv_flicker(" + rounds + ", " + vfx.salt(0) + " ^ " + (apart ? "floatBitsToUint(" + vfx.random(0) + ")" : "uint(pv_systemSeed)") + ")";
            }
        } + ")"));
    }
}
