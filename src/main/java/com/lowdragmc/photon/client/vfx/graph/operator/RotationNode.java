package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import java.util.List;

/** An orientation, as the {@code orientation} attribute takes it. */
@NodeAttribute(name = "vfx_rotation", group = "vfx_operator/vfx_rotation", graphTypes = VFXGraph.class, priority = 10)
public class RotationNode extends VFXOperator {
    private static final String FROM = "from";
    private static final String ANGLES = "Angles";
    private static final String AXIS = "Axis And Angle";
    private static final String LOOK = "Forward And Up";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, FROM, List.of(ANGLES, AXIS, LOOK));
    }

    private String from() {
        return option(FROM, String.class, ANGLES);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        switch (from()) {
            case AXIS -> {
                vector(context, "axis", 0, 1, 0);
                number(context, "angle", 0f);
            }
            case LOOK -> {
                vector(context, "forward", 0, 0, 1);
                vector(context, "up", 0, 1, 0);
            }
            default -> vector(context, "angles", 0, 0, 0);
        }
        context.addOutputPort("rotation", RenderTypeGraphTypes.VEC4);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        ctx.output("rotation", new ShaderExpr(switch (from()) {
            case AXIS -> "pv_axisAngle(" + ctx.input("axis") + ", " + ctx.input("angle") + ")";
            case LOOK -> "pv_look(" + ctx.input("forward") + ", " + ctx.input("up") + ")";
            default -> "pv_euler(" + ctx.input("angles") + ")";
        }, GlslType.VEC4));
    }
}
