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
import org.joml.Vector3f;
import org.joml.Vector4f;

/** Turns a vector by an orientation, or puts one orientation on top of another. */
@NodeAttribute(name = "vfx_rotate", group = "vfx_operator/vfx_rotation", graphTypes = VFXGraph.class, priority = 9)
public class RotateNode extends VFXOperator {
    private static final String WHAT = "what";
    private static final String VECTOR = "Vector";
    private static final String BACK = "Vector Back";
    private static final String ROTATION = "Rotation";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, WHAT, List.of(VECTOR, BACK, ROTATION));
    }

    private boolean turnsRotation() {
        return ROTATION.equals(option(WHAT, String.class, VECTOR));
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        var type = turnsRotation() ? RenderTypeGraphTypes.VEC4 : RenderTypeGraphTypes.VEC3;
        context.addInputPort("rotation", RenderTypeGraphTypes.VEC4).withDefaultValue(new Vector4f(0, 0, 0, 1));
        context.addInputPort("in", type).withDefaultValue(turnsRotation() ? new Vector4f(0, 0, 0, 1) : new Vector3f());
        context.addOutputPort("out", type);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var rotation = ctx.input("rotation");
        var in = ctx.input("in");
        if (turnsRotation()) {
            ctx.output("out", new ShaderExpr("pv_multiply(" + rotation + ", " + in + ")", GlslType.VEC4));
        } else {
            boolean back = BACK.equals(option(WHAT, String.class, VECTOR));
            ctx.output("out", new ShaderExpr("pv_rotate(" + (back ? "pv_conjugate(" + rotation + ")" : rotation) + ", " + in + ")",
                    GlslType.VEC3));
        }
    }
}
