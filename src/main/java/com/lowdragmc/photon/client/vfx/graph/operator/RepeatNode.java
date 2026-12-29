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

/** Seconds as a share of a length, again and again: what a curve or a gradient is read at. */
@NodeAttribute(name = "vfx_repeat", group = "vfx_operator/vfx_system", graphTypes = VFXGraph.class, priority = 8)
public class RepeatNode extends VFXOperator {
    public static final String MODE = "mode";
    public static final String AGAIN = "Over and Over";
    public static final String BACK_AND_FORTH = "Back and Forth";
    public static final String ONCE = "Once";
    public static final String LENGTH = "length";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, TIME, SECONDS);
        choice(context, MODE, List.of(AGAIN, BACK_AND_FORTH, ONCE));
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        secondsPort(context);
        number(context, LENGTH, 1f);
        number(context, "begins", 0f);
        context.addOutputPort("share", TypeHandles.FLOAT);
        context.addOutputPort("round", TypeHandles.INT);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var rounds = ctx.temp(GlslType.FLOAT, "(" + seconds(ctx, vfx) + " - " + ctx.input("begins") + ") / max(" + ctx.input(LENGTH) + ", 1e-6)");
        ctx.output("share", ctx.temp(GlslType.FLOAT, switch (option(MODE, String.class, AGAIN)) {
            case BACK_AND_FORTH -> "1.0 - abs(2.0 * fract(0.5 * " + rounds + ") - 1.0)";
            case ONCE -> "clamp(" + rounds + ", 0.0, 1.0)";
            default -> "fract(" + rounds + ")";
        }));
        ctx.output("round", new ShaderExpr("int(floor(" + rounds + "))", GlslType.INT));
    }
}
